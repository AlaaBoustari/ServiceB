package com.bankati.switching.service;

import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import com.bankati.switching.client.IssuerClient;
import com.bankati.switching.client.Outcome;
import com.bankati.switching.client.TokenizationClient;
import com.bankati.switching.domain.BinRoute;
import com.bankati.switching.domain.Channel;
import com.bankati.switching.domain.Money;
import com.bankati.switching.domain.RefusalCode;
import com.bankati.switching.domain.SwitchTransaction;
import com.bankati.switching.domain.TransactionStatus;
import com.bankati.switching.dto.AuthenticatedPayment;
import com.bankati.switching.dto.AuthenticationRequest;
import com.bankati.switching.dto.AuthenticationResponse;
import com.bankati.switching.dto.AuthorizationRequest;
import com.bankati.switching.dto.AuthorizationResponse;
import com.bankati.switching.dto.CardPayment;
import com.bankati.switching.dto.Merchant;
import com.bankati.switching.dto.ResolvedWalletPayment;
import com.bankati.switching.dto.WalletPayment;
import com.bankati.switching.exception.BusinessException;
import com.bankati.switching.repository.BinRouteRepository;

/**
 * Le facteur : enregistre, contrôle, choisit la banque, transmet, puis enregistre la réponse.
 *
 * Pas de @Transactional ici : attendre une banque pendant 5 secondes avec une transaction ouverte
 * bloquerait vite toutes les connexions à la base.
 */
@Service
public class PaymentRelay {

    private final TransactionJournal journal;
    private final FraudRules fraudRules;
    private final BinRouteRepository binRoutes;
    private final IssuerClient issuerClient;
    private final CardFingerprint fingerprint;
    private final TokenizationClient tokenizationClient;

    public PaymentRelay(TransactionJournal journal, FraudRules fraudRules, BinRouteRepository binRoutes,
                        IssuerClient issuerClient, CardFingerprint fingerprint,
                        TokenizationClient tokenizationClient) {
        this.journal = journal;
        this.fraudRules = fraudRules;
        this.binRoutes = binRoutes;
        this.issuerClient = issuerClient;
        this.fingerprint = fingerprint;
        this.tokenizationClient = tokenizationClient;
    }

    public AuthenticationResponse authenticate(AuthenticationRequest request) {
        SwitchTransaction t = register(request.transactionId(), request.amount(), request.currency(), Channel.EN_LIGNE,
                request.merchant(), request.card());
        if (t.getStatus() == TransactionStatus.ANNULEE) {
            throw BusinessException.conflict("INVALID_TRANSITION", "Paiement déjà annulé");
        }
        if (!t.isPending() || t.getAuthenticationId() != null) {
            return AuthenticationResponse.of(t);
        }

        t = control(t);
        if (!t.isPending()) {
            return AuthenticationResponse.of(t);
        }
        // Aucun argent ne bouge à cette étape : sans réponse de la banque, un refus simple suffit.
        t = switch (issuerClient.authenticate(issuerOf(t), request)) {
            case Outcome.Answered<AuthenticationResponse>(AuthenticationResponse answer) ->
                    answer.authenticationId() != null
                            ? journal.otpSent(t.getId(), answer.authenticationId(), answer.expiresAt())
                            : journal.refuse(t.getId(), answer.refusalCode(), "décision de la banque");
            case Outcome.NotSent<AuthenticationResponse>(String reason) ->
                    journal.refuse(t.getId(), RefusalCode.BANQUE_INDISPONIBLE, reason);
            case Outcome.Unknown<AuthenticationResponse>(String reason) ->
                    journal.refuse(t.getId(), RefusalCode.BANQUE_INDISPONIBLE, reason);
        };
        return AuthenticationResponse.of(t);
    }

    /** Vide si le résultat est inconnu : une annulation part vers la banque et A garde EN_ATTENTE. */
    public Optional<AuthorizationResponse> authorize(AuthorizationRequest request) {
        return switch (request.payment()) {
            case AuthenticatedPayment payment when request.channel() == Channel.EN_LIGNE ->
                    send(afterOtp(request, payment), request);
            case CardPayment card when request.channel() == Channel.TERMINAL -> {
                SwitchTransaction t = register(request.transactionId(), request.amount(), request.currency(),
                        Channel.TERMINAL, request.merchant(), card);
                yield send(isNew(t) ? control(t) : t, request);
            }
            case WalletPayment wallet when request.channel() == Channel.TERMINAL -> payByPhone(request, wallet);
            default -> throw BusinessException.badRequest(
                    "EN_LIGNE exige AUTHENTIFICATION, TERMINAL exige CARTE ou JETON");
        };
    }

    /**
     * Le cryptogramme est vérifié AVANT tout appel à la banque : un QR code rejoué ne l'atteint jamais.
     * Le service de jetons reconnaît transactionId. Si A envoie deux fois la même demande, ce n'est pas un rejeu.
     */
    private Optional<AuthorizationResponse> payByPhone(AuthorizationRequest request, WalletPayment wallet) {
        SwitchTransaction t = register(new SwitchTransaction(request.transactionId(),
                hash(request.amount(), request.currency(), Channel.TERMINAL, request.merchant(),
                        "%s|%d|%s|%s".formatted(wallet.token(), wallet.counter(), wallet.generatedAt(),
                                wallet.cryptogram())),
                Money.fromCents(request.amount()), request.currency(), Channel.TERMINAL,
                request.merchant().merchantId(), request.merchant().name(), request.merchant().country(), true));
        if (!isNew(t)) {
            return answer(t);
        }
        TokenizationClient.Resolution resolution = tokenizationClient.resolve(t.getId(), wallet).orElse(null);
        if (resolution == null) {
            return answer(journal.refuse(t.getId(), RefusalCode.BANQUE_INDISPONIBLE, "service de jetons sans réponse"));
        }
        if (!resolution.valid()) {
            return answer(journal.refuse(t.getId(), RefusalCode.SUSPICION_FRAUDE, resolution.reason()));
        }
        t = journal.cardKnown(t.getId(), resolution.pan(), fingerprint.ofPan(resolution.pan()));
        return send(t.isPending() ? control(t) : t,
                request.with(new ResolvedWalletPayment(resolution.pan(), resolution.expiry())));
    }

    private Optional<AuthorizationResponse> send(SwitchTransaction t, AuthorizationRequest request) {
        if (!t.isPending()) {
            return answer(t);
        }
        if (!journal.claimAuthorization(t.getId())) {
            // Déjà envoyée par une autre requête : surtout ne pas l'envoyer deux fois.
            return answer(journal.find(t.getId()).orElseThrow());
        }
        return answer(switch (issuerClient.authorize(issuerOf(t), request)) {
            case Outcome.Answered<AuthorizationResponse>(AuthorizationResponse answer) ->
                    journal.decided(t.getId(), answer);
            case Outcome.NotSent<AuthorizationResponse>(String reason) ->
                    journal.refuse(t.getId(), RefusalCode.BANQUE_INDISPONIBLE, reason);
            case Outcome.Unknown<AuthorizationResponse>(String reason) -> journal.unknownResult(t.getId(), reason);
        });
    }

    private static boolean isNew(SwitchTransaction t) {
        return t.isPending() && t.getAuthorizationRequestedAt() == null;
    }

    private static Optional<AuthorizationResponse> answer(SwitchTransaction t) {
        return t.isPending() ? Optional.empty() : Optional.of(AuthorizationResponse.of(t));
    }

    private SwitchTransaction afterOtp(AuthorizationRequest request, AuthenticatedPayment payment) {
        SwitchTransaction t = journal.find(request.transactionId()).orElseThrow(() ->
                BusinessException.conflict("INVALID_TRANSITION", "L'étape d'authentification n'a pas eu lieu"));
        if (!t.isSamePayment(Money.fromCents(request.amount()), request.currency(), request.merchant().merchantId(),
                payment.authenticationId())) {
            throw BusinessException.conflict("IDEMPOTENCY_CONFLICT", "Différent du paiement authentifié");
        }
        return t;
    }

    private SwitchTransaction register(UUID id, long amount, String currency, Channel channel, Merchant merchant,
                                       CardPayment card) {
        SwitchTransaction received = new SwitchTransaction(id,
                hash(amount, currency, channel, merchant, card.pan() + "|" + card.expiry()), Money.fromCents(amount),
                currency, channel, merchant.merchantId(), merchant.name(), merchant.country(), false);
        received.cardKnown(card.pan(), fingerprint.ofPan(card.pan()));
        return register(received);
    }

    private SwitchTransaction register(SwitchTransaction received) {
        try {
            return journal.register(received);
        } catch (DataIntegrityViolationException ex) {
            // La clé primaire a bloqué un doublon arrivé au même instant.
            return journal.existing(received);
        }
    }

    private String hash(long amount, String currency, Channel channel, Merchant merchant, String payment) {
        return fingerprint.ofRequest("%d|%s|%s|%s|%s|%s|%s".formatted(amount, currency, channel,
                merchant.merchantId(), merchant.name(), merchant.country(), payment));
    }

    /** Contrôles faits par B lui-même, avant de déranger la banque. */
    private SwitchTransaction control(SwitchTransaction t) {
        if (!binRoutes.existsById(t.getBin())) {
            return journal.refuse(t.getId(), RefusalCode.CARTE_INVALIDE, "aucune banque pour le BIN " + t.getBin());
        }
        Optional<String> suspicion = fraudRules.suspicion(t);
        return suspicion.isPresent()
                ? journal.refuse(t.getId(), RefusalCode.SUSPICION_FRAUDE, suspicion.get())
                : t;
    }

    String issuerOf(SwitchTransaction t) {
        return binRoutes.findById(t.getBin()).map(BinRoute::getIssuerCode).orElseThrow();
    }
}

package com.bankati.switching.service;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.bankati.switching.domain.CancellationReason;
import com.bankati.switching.domain.RefusalCode;
import com.bankati.switching.domain.Reversal;
import com.bankati.switching.domain.SwitchTransaction;
import com.bankati.switching.domain.TransactionEvent;
import com.bankati.switching.dto.AuthorizationResponse;
import com.bankati.switching.exception.BusinessException;
import com.bankati.switching.repository.ReversalRepository;
import com.bankati.switching.repository.SwitchTransactionRepository;
import com.bankati.switching.repository.TransactionEventRepository;

/**
 * Seul endroit qui écrit dans le journal. Chaque méthode est une transaction courte :
 * aucune n'attend la réponse d'une banque.
 */
@Component
public class TransactionJournal {

    private static final Logger log = LoggerFactory.getLogger(TransactionJournal.class);

    private final SwitchTransactionRepository transactions;
    private final TransactionEventRepository events;
    private final ReversalRepository reversals;

    public TransactionJournal(SwitchTransactionRepository transactions, TransactionEventRepository events,
                              ReversalRepository reversals) {
        this.transactions = transactions;
        this.events = events;
        this.reversals = reversals;
    }

    /** Enregistre la demande AVANT tout appel. Après une panne, le journal garde donc sa trace. */
    @Transactional
    public SwitchTransaction register(SwitchTransaction received) {
        Optional<SwitchTransaction> existing = transactions.findById(received.getId());
        if (existing.isPresent()) {
            return sameContent(existing.get(), received);
        }
        SwitchTransaction saved = transactions.save(received);
        event(saved.getId(), "RECUE", received.isWallet() ? "QR code du téléphone" : received.getMaskedPan());
        return saved;
    }

    /** Appelé quand deux demandes identiques sont arrivées en même temps et que l'autre a gagné. */
    @Transactional(readOnly = true)
    public SwitchTransaction existing(SwitchTransaction received) {
        return sameContent(transactions.findById(received.getId()).orElseThrow(), received);
    }

    @Transactional(readOnly = true)
    public Optional<SwitchTransaction> find(UUID id) {
        return transactions.findById(id);
    }

    /** Le jeton est converti : B sait maintenant quelle carte paie, donc quelle banque appeler. */
    @Transactional
    public SwitchTransaction cardKnown(UUID id, String pan, String panFingerprint) {
        SwitchTransaction t = transactions.findByIdForUpdate(id).orElseThrow();
        if (t.isPending() && t.getBin() == null) {
            t.cardKnown(pan, panFingerprint);
            event(id, "JETON_VERIFIE", t.getMaskedPan());
        }
        return t;
    }

    @Transactional
    public SwitchTransaction otpSent(UUID id, UUID authenticationId, Instant expiresAt) {
        return update(id, "OTP_DEMANDE", null, t -> t.otpSent(authenticationId, expiresAt));
    }

    @Transactional
    public SwitchTransaction refuse(UUID id, RefusalCode code, String reason) {
        return update(id, "REFUSEE", code + " : " + reason, t -> t.refuse(code, Instant.now()));
    }

    /**
     * Réserve le droit d'envoyer l'autorisation. Le verrou garantit qu'une seule requête l'obtient,
     * même si A envoie deux fois la même demande au même instant.
     */
    @Transactional
    public boolean claimAuthorization(UUID id) {
        SwitchTransaction t = transactions.findByIdForUpdate(id).orElseThrow();
        if (!t.isPending() || t.getAuthorizationRequestedAt() != null) {
            return false;
        }
        t.authorizationSent();
        event(id, "AUTORISATION_ENVOYEE", null);
        return true;
    }

    @Transactional
    public SwitchTransaction decided(UUID id, AuthorizationResponse response) {
        return update(id, response.status().name(),
                response.refusalCode() == null ? null : response.refusalCode().name(),
                t -> {
                    switch (response.status()) {
                        case AUTORISEE -> t.authorize(response.authorizationCode(), response.decidedAt());
                        case REFUSEE -> t.refuse(response.refusalCode(), response.decidedAt());
                        case ANNULEE -> t.cancel(response.decidedAt());
                        default -> throw new IllegalStateException("Statut inattendu de la banque : " + response.status());
                    }
                });
    }

    /**
     * Pas de réponse : l'argent est peut-être réservé. L'annulation est enregistrée dans la MÊME
     * transaction que le constat, donc on ne peut pas avoir l'un sans l'autre.
     */
    @Transactional
    public SwitchTransaction unknownResult(UUID id, String reason) {
        SwitchTransaction t = transactions.findByIdForUpdate(id).orElseThrow();
        if (t.isPending()) {
            event(id, "RESULTAT_INCONNU", reason);
            openReversal(id, CancellationReason.TIMEOUT);
        }
        return t;
    }

    /** À appeler avec la transaction déjà verrouillée. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void openReversal(UUID id, CancellationReason reason) {
        if (!reversals.existsById(id)) {
            reversals.save(new Reversal(id, reason));
            event(id, "ANNULATION_DEMANDEE", reason.name());
        }
    }

    /** Ajoute une ligne au journal sans changer la transaction. */
    @Transactional
    public void record(UUID id, String type, String detail) {
        event(id, type, detail);
    }

    private SwitchTransaction update(UUID id, String eventType, String detail, Consumer<SwitchTransaction> change) {
        SwitchTransaction t = transactions.findByIdForUpdate(id).orElseThrow();
        // Un doublon traité en parallèle a pu déjà conclure : on garde le premier résultat.
        // Et si une annulation est en route, une réponse tardive ne compte plus : l'annulation décidera.
        if (t.isPending() && !reversals.existsById(id)) {
            change.accept(t);
            event(id, eventType, detail);
        }
        return t;
    }

    private void event(UUID id, String type, String detail) {
        events.save(new TransactionEvent(id, type, detail));
        log.info("Journal {} {}", type, detail == null ? "" : detail);
    }

    private static SwitchTransaction sameContent(SwitchTransaction existing, SwitchTransaction received) {
        if (existing.isCancelledBeforeRequest()) {
            return existing;
        }
        if (!existing.getRequestHash().equals(received.getRequestHash())) {
            throw BusinessException.conflict("IDEMPOTENCY_CONFLICT", "Transaction déjà reçue avec un contenu différent");
        }
        return existing;
    }
}

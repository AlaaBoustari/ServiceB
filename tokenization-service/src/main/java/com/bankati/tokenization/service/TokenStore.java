package com.bankati.tokenization.service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.bankati.tokenization.config.TokenProperties;
import com.bankati.tokenization.crypto.TokenCrypto;
import com.bankati.tokenization.domain.CardToken;
import com.bankati.tokenization.domain.InvalidReason;
import com.bankati.tokenization.domain.Resolution;
import com.bankati.tokenization.dto.ResolutionResponse;
import com.bankati.tokenization.dto.TokenRequest;
import com.bankati.tokenization.dto.TokenResponse;
import com.bankati.tokenization.dto.WalletPayment;
import com.bankati.tokenization.exception.BusinessException;
import com.bankati.tokenization.repository.CardTokenRepository;
import com.bankati.tokenization.repository.ResolutionRepository;

/** Coffre des jetons. Chaque méthode est UNE transaction de base de données. */
@Component
public class TokenStore {

    private static final Logger log = LoggerFactory.getLogger(TokenStore.class);
    private static final String PAN = "pan";
    private static final String DEVICE_KEY = "cle";

    private final CardTokenRepository tokens;
    private final ResolutionRepository resolutions;
    private final TokenCrypto crypto;
    private final TokenProperties properties;

    public TokenStore(CardTokenRepository tokens, ResolutionRepository resolutions, TokenCrypto crypto,
                      TokenProperties properties) {
        this.tokens = tokens;
        this.resolutions = resolutions;
        this.crypto = crypto;
        this.properties = properties;
    }

    @Transactional
    public TokenResponse create(TokenRequest request) {
        String token = crypto.newToken();
        byte[] deviceKey = crypto.newDeviceKey();
        tokens.save(new CardToken(token,
                crypto.encrypt(request.pan().getBytes(StandardCharsets.UTF_8), token, PAN), request.expiry(),
                crypto.encrypt(deviceKey, token, DEVICE_KEY)));
        log.info("Jeton créé");
        return new TokenResponse(token, Base64.getEncoder().encodeToString(deviceKey));
    }

    @Transactional
    public void delete(String token) {
        tokens.findById(token).ifPresent(CardToken::delete);
        log.info("Jeton supprimé");
    }

    /**
     * Le cryptogramme est consommé AVANT de répondre, dans la même transaction que la décision.
     * Deux copies arrivées ensemble passent toutes les deux le contrôle existsBy..., mais l'index unique
     * n'en laisse enregistrer qu'une. L'autre repasse ici et reçoit CRYPTOGRAMME_REJOUE.
     */
    @Transactional
    public ResolutionResponse resolve(UUID transactionId, WalletPayment payment) {
        String hash = TokenCrypto.requestHash(payment);
        CardToken token = tokens.findById(payment.token()).filter(t -> !t.isDeleted()).orElse(null);
        Resolution existing = resolutions.findById(transactionId).orElse(null);
        if (existing != null) {
            if (!existing.getRequestHash().equals(hash)) {
                throw BusinessException.conflict("IDEMPOTENCY_CONFLICT", "Transaction déjà reçue avec un autre QR code");
            }
            log.info("Demande déjà traitée, même réponse renvoyée");
            return answer(transactionId, existing.getReason(), token);
        }
        InvalidReason reason = check(payment, token);
        resolutions.saveAndFlush(new Resolution(transactionId, hash, payment.token(), payment.counter(), reason));
        log.info("Cryptogramme {}", reason == null ? "accepté" : "refusé : " + reason);
        return answer(transactionId, reason, token);
    }

    private InvalidReason check(WalletPayment payment, CardToken token) {
        if (token == null) {
            return InvalidReason.JETON_INCONNU;
        }
        if (!crypto.isAuthentic(payment, crypto.decrypt(token.getDeviceKeyEncrypted(), token.getToken(), DEVICE_KEY))) {
            return InvalidReason.CRYPTOGRAMME_INVALIDE;
        }
        if (resolutions.existsByTokenAndCounterAndReasonIsNull(payment.token(), payment.counter())) {
            return InvalidReason.CRYPTOGRAMME_REJOUE;
        }
        Instant now = Instant.now();
        boolean tooOld = payment.generatedAt().isBefore(now.minus(properties.validity()));
        boolean inTheFuture = payment.generatedAt().isAfter(now.plus(properties.clockSkew()));
        return tooOld || inTheFuture ? InvalidReason.CRYPTOGRAMME_EXPIRE : null;
    }

    /** Si le jeton a été supprimé depuis la première réponse, son numéro n'existe plus : la sécurité passe avant. */
    private ResolutionResponse answer(UUID transactionId, InvalidReason reason, CardToken token) {
        if (reason != null) {
            return ResolutionResponse.invalid(transactionId, reason);
        }
        if (token == null) {
            return ResolutionResponse.invalid(transactionId, InvalidReason.JETON_INCONNU);
        }
        String pan = new String(crypto.decrypt(token.getPanEncrypted(), token.getToken(), PAN), StandardCharsets.UTF_8);
        return ResolutionResponse.valid(transactionId, pan, token.getExpiry());
    }
}

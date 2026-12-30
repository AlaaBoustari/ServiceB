package com.bankati.switching.dto;

import java.time.Instant;
import java.util.UUID;

import com.bankati.switching.domain.RefusalCode;
import com.bankati.switching.domain.SwitchTransaction;
import com.bankati.switching.domain.TransactionStatus;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Reçue de C et renvoyée à A : le format est le même dans les deux contrats. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AuthorizationResponse(
        UUID transactionId,
        TransactionStatus status,
        RefusalCode refusalCode,
        String authorizationCode,
        String maskedPan,
        Instant decidedAt
) {
    public static AuthorizationResponse of(SwitchTransaction t) {
        TransactionStatus status = switch (t.getStatus()) {
            case CAPTUREE, REMBOURSEE -> TransactionStatus.AUTORISEE;
            default -> t.getStatus();
        };
        return new AuthorizationResponse(t.getId(), status, t.getRefusalCode(), t.getAuthorizationCode(),
                t.getMaskedPan(), t.getDecidedAt());
    }
}

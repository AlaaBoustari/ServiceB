package com.bankati.switching.dto;

import java.time.Instant;
import java.util.UUID;

import com.bankati.switching.domain.RefusalCode;
import com.bankati.switching.domain.SwitchTransaction;
import com.bankati.switching.domain.TransactionStatus;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Reçue de C et renvoyée à A : le format est le même dans les deux contrats. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AuthenticationResponse(
        UUID transactionId,
        String status,
        UUID authenticationId,
        Instant expiresAt,
        String maskedPan,
        RefusalCode refusalCode
) {
    public static AuthenticationResponse of(SwitchTransaction t) {
        if (t.getStatus() == TransactionStatus.REFUSEE) {
            return new AuthenticationResponse(t.getId(), "REFUSEE", null, null, null, t.getRefusalCode());
        }
        return new AuthenticationResponse(t.getId(), "OTP_REQUIS", t.getAuthenticationId(),
                t.getAuthenticationExpiresAt(), t.getMaskedPan(), null);
    }
}

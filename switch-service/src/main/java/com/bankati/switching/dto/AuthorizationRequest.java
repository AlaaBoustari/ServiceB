package com.bankati.switching.dto;

import java.time.Instant;
import java.util.UUID;

import com.bankati.switching.domain.Channel;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record AuthorizationRequest(
        @NotNull UUID transactionId,
        @NotNull @Min(1) @Max(100_000_000) Long amount,
        @NotNull @Pattern(regexp = "MAD") String currency,
        @NotNull Channel channel,
        @NotNull @Valid Merchant merchant,
        @NotNull @Valid PaymentMethod payment,
        @NotNull Instant requestedAt
) {
    /** Même demande, avec le vrai numéro à la place du jeton. */
    public AuthorizationRequest with(PaymentMethod payment) {
        return new AuthorizationRequest(transactionId, amount, currency, channel, merchant, payment, requestedAt);
    }
}

package com.bankati.switching.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** clearingDate est absente quand A l'envoie, et ajoutée par B avant de transmettre à C. */
public record RefundRequest(
        @NotNull UUID refundId,
        @NotNull UUID transactionId,
        @NotNull @Min(1) @Max(100_000_000) Long amount,
        @NotNull @Pattern(regexp = "MAD") String currency,
        LocalDate clearingDate,
        @NotNull Instant requestedAt
) {
}

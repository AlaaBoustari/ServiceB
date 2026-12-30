package com.bankati.switching.dto;

import java.time.Instant;
import java.util.UUID;

import com.bankati.switching.domain.CancellationReason;

import jakarta.validation.constraints.NotNull;

/** Même format de A vers B et de B vers C. */
public record CancellationRequest(
        @NotNull UUID transactionId,
        @NotNull CancellationReason reason,
        @NotNull Instant requestedAt
) {
}

package com.bankati.switching.dto;

import com.bankati.switching.failure.FailureMode;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** La panne s'arrête seule après ce nombre de minutes (10 par défaut). */
public record FailureModeRequest(@NotNull FailureMode mode, @Min(1) @Max(60) Integer minutes) {
}

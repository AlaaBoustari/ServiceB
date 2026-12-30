package com.bankati.switching.dto;

import java.time.Instant;
import java.util.Map;

import com.bankati.switching.failure.FailureMode;

/** circuits : état du disjoncteur de chaque banque. */
public record FailureModeView(FailureMode mode, Instant until, Map<String, CircuitState> circuits,
                              long pendingReversals) {

    public enum CircuitState {
        FERME, OUVERT, ESSAI
    }
}

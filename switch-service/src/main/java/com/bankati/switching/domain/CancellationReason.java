package com.bankati.switching.domain;

public enum CancellationReason {
    /** Pas de réponse à temps. */
    TIMEOUT,
    COMMERCANT,
    ABANDON_CLIENT
}

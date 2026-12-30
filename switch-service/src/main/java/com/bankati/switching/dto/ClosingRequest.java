package com.bankati.switching.dto;

import jakarta.validation.constraints.NotNull;

/** forgetOne : oublie volontairement la dernière opération, pour montrer que la banque détecte l'écart. */
public record ClosingRequest(@NotNull Boolean forgetOne) {
}

package com.bankati.tokenization.dto;

import java.time.Instant;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Contenu du QR code. type vaut toujours JETON. */
public record WalletPayment(
        @NotNull @Pattern(regexp = "JETON") String type,
        @NotNull @Pattern(regexp = "tok_[A-Za-z0-9]{24}") String token,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") String cryptogram,
        @NotNull @Min(1) Long counter,
        @NotNull Instant generatedAt
) {
    @Override
    public String toString() {
        return "WalletPayment[masqué]";
    }
}

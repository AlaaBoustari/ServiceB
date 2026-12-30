package com.bankati.tokenization.dto;

import java.time.YearMonth;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record TokenRequest(@NotNull @Pattern(regexp = "[0-9]{16}") String pan, @NotNull YearMonth expiry) {

    @Override
    public String toString() {
        return "TokenRequest[masqué]";
    }
}

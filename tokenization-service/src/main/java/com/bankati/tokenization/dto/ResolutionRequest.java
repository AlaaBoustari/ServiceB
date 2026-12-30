package com.bankati.tokenization.dto;

import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

public record ResolutionRequest(@NotNull UUID transactionId, @NotNull @Valid WalletPayment payment) {
}

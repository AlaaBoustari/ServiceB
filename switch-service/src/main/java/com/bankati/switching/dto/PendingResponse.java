package com.bankati.switching.dto;

import java.util.UUID;

import com.bankati.switching.domain.TransactionStatus;

public record PendingResponse(UUID transactionId, TransactionStatus status) {
}

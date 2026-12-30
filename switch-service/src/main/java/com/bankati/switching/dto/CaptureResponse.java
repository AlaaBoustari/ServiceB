package com.bankati.switching.dto;

import java.time.LocalDate;
import java.util.UUID;

import com.bankati.switching.domain.TransactionStatus;

public record CaptureResponse(UUID transactionId, TransactionStatus status, LocalDate clearingDate) {
}

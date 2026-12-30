package com.bankati.switching.clearing;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.bankati.switching.domain.OperationType;

/** Une ligne D du fichier. Le numéro de carte est masqué. */
public record ClearingLine(OperationType type, UUID operationId, UUID transactionId, BigDecimal amount, Instant at,
                           String maskedPan) {
}

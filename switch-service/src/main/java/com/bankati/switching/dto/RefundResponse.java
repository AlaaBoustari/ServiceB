package com.bankati.switching.dto;

import java.time.LocalDate;
import java.util.UUID;

import com.bankati.switching.domain.TransactionStatus;

/** refundedTotal : total remboursé et confirmé sur ce paiement, celui-ci compris. */
public record RefundResponse(UUID refundId, UUID transactionId, TransactionStatus transactionStatus,
                             long refundedTotal, LocalDate clearingDate) {
}

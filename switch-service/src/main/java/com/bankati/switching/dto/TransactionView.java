package com.bankati.switching.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.bankati.switching.domain.Money;
import com.bankati.switching.domain.OperationStatus;
import com.bankati.switching.domain.OperationType;
import com.bankati.switching.domain.RefusalCode;
import com.bankati.switching.domain.SettlementOperation;
import com.bankati.switching.domain.SwitchTransaction;
import com.bankati.switching.domain.TransactionStatus;

/** amount et currency sont absents si l'annulation est arrivée avant la demande : B ne les connaît pas. */
public record TransactionView(UUID transactionId, TransactionStatus status, RefusalCode refusalCode,
                              String authorizationCode, Long amount, String currency, long refundedTotal,
                              List<RefundView> refunds, String maskedPan, Instant updatedAt) {

    public record RefundView(UUID refundId, long amount, OperationStatus status) {
    }

    public static TransactionView of(SwitchTransaction t, List<SettlementOperation> operations) {
        List<RefundView> refunds = operations.stream()
                .filter(o -> o.getType() == OperationType.REMBOURSEMENT)
                .map(o -> new RefundView(o.getId(), Money.toCents(o.getAmount()), o.getStatus()))
                .toList();
        long refundedTotal = refunds.stream().filter(r -> r.status() == OperationStatus.EFFECTUE)
                .mapToLong(RefundView::amount).sum();
        return new TransactionView(t.getId(), t.getStatus(), t.getRefusalCode(), t.getAuthorizationCode(),
                t.getAmount() == null ? null : Money.toCents(t.getAmount()), t.getCurrency(), refundedTotal, refunds,
                t.getMaskedPan(), t.getUpdatedAt());
    }
}

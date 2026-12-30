package com.bankati.switching.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Capture ou remboursement : une ligne du futur fichier de compensation. */
@Entity
@Table(name = "settlement_operations")
public class SettlementOperation {

    @Id
    private UUID id;

    @Column(name = "transaction_id", nullable = false, updatable = false)
    private UUID transactionId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 15)
    private OperationType type;

    @Column(nullable = false, updatable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    /** Fixée une fois pour toutes ici, puis envoyée à la banque dans le même message. */
    @Column(name = "clearing_date", nullable = false, updatable = false)
    private LocalDate clearingDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private OperationStatus status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected SettlementOperation() {
        // requis par JPA
    }

    private SettlementOperation(UUID id, UUID transactionId, OperationType type, BigDecimal amount,
                                LocalDate clearingDate) {
        this.id = id;
        this.transactionId = transactionId;
        this.type = type;
        this.amount = amount;
        this.clearingDate = clearingDate;
        this.status = OperationStatus.EN_ATTENTE;
        this.createdAt = Instant.now();
        this.nextAttemptAt = createdAt;
    }

    public static SettlementOperation capture(UUID transactionId, BigDecimal amount, LocalDate clearingDate) {
        return new SettlementOperation(transactionId, transactionId, OperationType.CAPTURE, amount, clearingDate);
    }

    public static SettlementOperation refund(UUID refundId, UUID transactionId, BigDecimal amount,
                                             LocalDate clearingDate) {
        return new SettlementOperation(refundId, transactionId, OperationType.REMBOURSEMENT, amount, clearingDate);
    }

    public boolean isPending() {
        return status == OperationStatus.EN_ATTENTE;
    }

    public boolean isDue(Instant now) {
        return isPending() && !nextAttemptAt.isAfter(now);
    }

    public void sending() {
        this.attempts++;
        this.nextAttemptAt = Resend.whileSending();
    }

    public void failed() {
        this.nextAttemptAt = Resend.after(attempts);
    }

    public void done() {
        this.status = OperationStatus.EFFECTUE;
    }

    public void refused() {
        this.status = OperationStatus.REFUSE;
    }

    /** Même remboursement que celui déjà reçu sous cet identifiant ? */
    public boolean isSameRefund(UUID transactionId, BigDecimal amount) {
        return type == OperationType.REMBOURSEMENT && this.transactionId.equals(transactionId)
                && this.amount.compareTo(amount) == 0;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTransactionId() {
        return transactionId;
    }

    public OperationType getType() {
        return type;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public LocalDate getClearingDate() {
        return clearingDate;
    }

    public OperationStatus getStatus() {
        return status;
    }

    public int getAttempts() {
        return attempts;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

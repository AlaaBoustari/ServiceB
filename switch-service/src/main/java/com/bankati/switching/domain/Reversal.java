package com.bankati.switching.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Annulation (reversal) à envoyer à la banque, jusqu'à ce qu'elle confirme.
 * Tant qu'elle existe sans confirmation, l'argent du client est peut-être bloqué.
 */
@Entity
@Table(name = "reversals")
public class Reversal {

    @Id
    @Column(name = "transaction_id")
    private UUID transactionId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CancellationReason reason;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    protected Reversal() {
        // requis par JPA
    }

    public Reversal(UUID transactionId, CancellationReason reason) {
        this.transactionId = transactionId;
        this.reason = reason;
        this.createdAt = Instant.now();
        this.nextAttemptAt = createdAt;
    }

    public boolean isDue(Instant now) {
        return confirmedAt == null && !nextAttemptAt.isAfter(now);
    }

    public void sending() {
        this.attempts++;
        this.nextAttemptAt = Resend.whileSending();
    }

    public void failed() {
        this.nextAttemptAt = Resend.after(attempts);
    }

    public void confirmed() {
        this.confirmedAt = Instant.now();
    }

    public UUID getTransactionId() {
        return transactionId;
    }

    public CancellationReason getReason() {
        return reason;
    }

    public int getAttempts() {
        return attempts;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public boolean isConfirmed() {
        return confirmedAt != null;
    }
}

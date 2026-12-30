package com.bankati.switching.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Une ligne du journal. */
@Entity
@Table(name = "transaction_events")
public class TransactionEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "transaction_id", nullable = false)
    private UUID transactionId;

    @Column(nullable = false, length = 40)
    private String type;

    @Column(length = 200)
    private String detail;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected TransactionEvent() {
        // requis par JPA
    }

    public TransactionEvent(UUID transactionId, String type, String detail) {
        this.transactionId = transactionId;
        this.type = type;
        this.detail = detail;
        this.createdAt = Instant.now();
    }

    public UUID getTransactionId() {
        return transactionId;
    }

    public String getType() {
        return type;
    }

    public String getDetail() {
        return detail;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

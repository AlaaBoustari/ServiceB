package com.bankati.tokenization.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Réponse donnée au switch pour une transaction. Elle ne change plus. */
@Entity
@Table(name = "resolutions")
public class Resolution {

    @Id
    @Column(name = "transaction_id")
    private UUID transactionId;

    @Column(name = "request_hash", nullable = false, updatable = false, length = 64)
    private String requestHash;

    @Column(nullable = false, updatable = false, length = 28)
    private String token;

    @Column(nullable = false, updatable = false)
    private long counter;

    /** null : cryptogramme bon. */
    @Enumerated(EnumType.STRING)
    @Column(updatable = false, length = 30)
    private InvalidReason reason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Resolution() {
        // requis par JPA
    }

    public Resolution(UUID transactionId, String requestHash, String token, long counter, InvalidReason reason) {
        this.transactionId = transactionId;
        this.requestHash = requestHash;
        this.token = token;
        this.counter = counter;
        this.reason = reason;
        this.createdAt = Instant.now();
    }

    public String getRequestHash() {
        return requestHash;
    }

    public InvalidReason getReason() {
        return reason;
    }
}

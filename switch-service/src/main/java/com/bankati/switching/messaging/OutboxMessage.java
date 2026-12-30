package com.bankati.switching.messaging;

import java.time.Instant;
import java.util.UUID;

import com.bankati.switching.domain.Resend;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Message à publier. Il reste en base jusqu'à ce que RabbitMQ confirme sa réception. */
@Entity
@Table(name = "outbox_messages")
public class OutboxMessage {

    @Id
    private UUID id;

    @Column(name = "routing_key", nullable = false, updatable = false, length = 100)
    private String routingKey;

    @Column(nullable = false, updatable = false, columnDefinition = "text")
    private String payload;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "published_at")
    private Instant publishedAt;

    protected OutboxMessage() {
        // requis par JPA
    }

    public OutboxMessage(UUID id, String routingKey, String payload) {
        this.id = id;
        this.routingKey = routingKey;
        this.payload = payload;
        this.createdAt = Instant.now();
        this.nextAttemptAt = createdAt;
    }

    public void published() {
        this.publishedAt = Instant.now();
    }

    public void failed() {
        this.attempts++;
        this.nextAttemptAt = Resend.after(attempts);
    }

    public UUID getId() {
        return id;
    }

    public String getRoutingKey() {
        return routingKey;
    }

    public String getPayload() {
        return payload;
    }
}

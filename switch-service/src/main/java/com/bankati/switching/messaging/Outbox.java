package com.bankati.switching.messaging;

import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Boîte d'envoi : le message est écrit en base avec le reste, puis publié juste après.
 * Écrire en base ET publier directement serait risqué : l'un des deux peut échouer seul.
 */
@Component
public class Outbox {

    private final OutboxMessageRepository messages;
    private final ObjectMapper mapper;

    public Outbox(OutboxMessageRepository messages, ObjectMapper mapper) {
        this.messages = messages;
        this.mapper = mapper;
    }

    /** À appeler dans la transaction qui produit l'événement. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void add(UUID eventId, String routingKey, Object event) {
        try {
            messages.save(new OutboxMessage(eventId, routingKey, mapper.writeValueAsString(event)));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Événement impossible à écrire en JSON", ex);
        }
    }
}

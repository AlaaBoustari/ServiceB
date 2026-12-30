package com.bankati.switching.messaging;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Publie les messages en attente. Si le service s'arrête entre l'envoi et la confirmation, le message part
 * deux fois : c'est prévu, le consommateur ignore un événement déjà reçu. Un message perdu serait pire.
 */
@Component
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
    private static final long CONFIRMATION_MS = 5_000;

    private final OutboxMessageRepository messages;
    private final RabbitTemplate rabbit;

    public OutboxPublisher(OutboxMessageRepository messages, RabbitTemplate rabbit) {
        this.messages = messages;
        this.rabbit = rabbit;
    }

    @Scheduled(fixedDelay = 1000)
    public void publishDue() {
        for (OutboxMessage message : messages.findDue(Instant.now(), Limit.of(20))) {
            try {
                publish(message);
                message.published();
                log.info("Événement publié {} id={}", message.getRoutingKey(), message.getId());
            } catch (AmqpException ex) {
                message.failed();
                log.warn("RabbitMQ ne répond pas, l'événement {} attend en base", message.getId());
            }
            messages.save(message);
        }
    }

    private void publish(OutboxMessage message) {
        Message amqp = MessageBuilder.withBody(message.getPayload().getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .setMessageId(message.getId().toString())
                .build();
        rabbit.invoke(channel -> {
            channel.send(MessagingConfig.EXCHANGE, message.getRoutingKey(), amqp);
            channel.waitForConfirmsOrDie(CONFIRMATION_MS);
            return null;
        });
    }
}

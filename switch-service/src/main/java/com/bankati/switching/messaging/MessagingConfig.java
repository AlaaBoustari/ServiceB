package com.bankati.switching.messaging;

import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Exchange des événements (contracts/EVENEMENTS.md). Chaque consommateur déclare sa propre file. */
@Configuration
public class MessagingConfig {

    static final String EXCHANGE = "cartati.events";

    @Bean
    TopicExchange events() {
        return new TopicExchange(EXCHANGE, true, false);
    }
}

package com.bankati.switching.service;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.bankati.switching.domain.SwitchTransaction;
import com.bankati.switching.repository.SwitchTransactionRepository;

/**
 * Trois règles simples demandées par le cahier. La raison précise reste dans le journal de B :
 * A et le client ne voient que SUSPICION_FRAUDE, pour ne pas aider un fraudeur.
 */
@Component
public class FraudRules {

    private final SwitchTransactionRepository transactions;
    private final FraudProperties limits;

    public FraudRules(SwitchTransactionRepository transactions, FraudProperties limits) {
        this.transactions = transactions;
        this.limits = limits;
    }

    /** La transaction contrôlée est déjà dans le journal : elle compte dans la fréquence. */
    public Optional<String> suspicion(SwitchTransaction t) {
        Instant now = Instant.now();
        if (t.getAmount().compareTo(limits.maxAmount()) > 0) {
            return Optional.of("montant inhabituel");
        }
        long lastMinute = transactions.countByPanFingerprintAndCreatedAtGreaterThanEqual(
                t.getPanFingerprint(), now.minus(Duration.ofMinutes(1)));
        if (lastMinute > limits.maxRequestsPerMinute()) {
            return Optional.of("fréquence anormale : " + lastMinute + " demandes en une minute");
        }
        if (transactions.paidInAnotherCountry(t.getPanFingerprint(), t.getMerchantCountry(),
                now.minus(limits.countryWindow()))) {
            return Optional.of("pays incohérent : " + t.getMerchantCountry());
        }
        return Optional.empty();
    }
}

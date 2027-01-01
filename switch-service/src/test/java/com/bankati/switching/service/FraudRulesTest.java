package com.bankati.switching.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.bankati.switching.domain.Channel;
import com.bankati.switching.domain.Money;
import com.bankati.switching.domain.SwitchTransaction;
import com.bankati.switching.repository.SwitchTransactionRepository;

class FraudRulesTest {
    private static final String FINGERPRINT = "test-fingerprint";
    private final SwitchTransactionRepository transactions = mock(SwitchTransactionRepository.class);
    private final FraudRules fraud = new FraudRules(transactions,
            new FraudProperties(5, Money.fromCents(2_000_000), Duration.ofHours(1)));

    @Test
    void detectsAmountAboveTheConfiguredLimit() {
        assertThat(fraud.suspicion(payment(2_000_001))).contains("montant inhabituel");
    }

    @Test
    void detectsTooManyRequestsForTheSameCard() {
        when(transactions.countByPanFingerprintAndCreatedAtGreaterThanEqual(eq(FINGERPRINT), any()))
                .thenReturn(6L);
        assertThat(fraud.suspicion(payment(19_990))).hasValueSatisfying(reason ->
                assertThat(reason).startsWith("fréquence anormale"));
    }

    @Test
    void detectsAnAcceptedPaymentInAnotherCountry() {
        when(transactions.paidInAnotherCountry(eq(FINGERPRINT), eq("MA"), any())).thenReturn(true);
        assertThat(fraud.suspicion(payment(19_990))).contains("pays incohérent : MA");
    }

    @Test
    void allowsPaymentsAtTheAmountAndFrequencyLimits() {
        when(transactions.countByPanFingerprintAndCreatedAtGreaterThanEqual(eq(FINGERPRINT), any()))
                .thenReturn(5L);
        assertThat(fraud.suspicion(payment(2_000_000))).isEmpty();
    }

    private static SwitchTransaction payment(long cents) {
        var transaction = new SwitchTransaction(UUID.randomUUID(), "request-hash", Money.fromCents(cents), "MAD",
                Channel.TERMINAL, UUID.randomUUID(), "Boutique test", "MA", false);
        transaction.cardKnown("9999011234560011", FINGERPRINT);
        return transaction;
    }
}

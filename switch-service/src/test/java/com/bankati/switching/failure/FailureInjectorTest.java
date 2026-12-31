package com.bankati.switching.failure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import java.net.ConnectException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;

import com.bankati.switching.client.IssuerProperties;
import com.bankati.switching.domain.TransactionStatus;
import com.bankati.switching.dto.AuthorizationResponse;
import com.bankati.switching.service.TransactionJournal;

class FailureInjectorTest {

    private final UUID id = UUID.randomUUID();
    private final AuthorizationResponse answer = new AuthorizationResponse(id, TransactionStatus.AUTORISEE,
            null, "ABC123", "999901******0011", Instant.parse("2026-12-22T14:01:00Z"));
    private final FailureSwitch failures = new FailureSwitch();
    private final TransactionJournal journal = mock(TransactionJournal.class);
    private final FailureInjector injector = new FailureInjector(failures, journal,
            new IssuerProperties(Map.of(), Duration.ofSeconds(1), Duration.ofMillis(10)));

    @Test
    void slowBankReturnsTimeoutThenDeliversTheLateRequest() {
        activate(FailureMode.BANQUE_LENTE);
        var calls = new AtomicInteger();

        assertThatThrownBy(() -> injector.disturb(id, () -> {
            calls.incrementAndGet();
            return answer;
        })).isInstanceOf(ResourceAccessException.class).hasCauseInstanceOf(HttpTimeoutException.class);

        verify(journal).record(id, "PANNE_SIMULEE", "BANQUE_LENTE");
        verify(journal, timeout(8_000)).record(id, "DEMANDE_TARDIVE",
                "la banque l'a reçue après l'annulation, réponse AUTORISEE");
        assertThat(calls).hasValue(1);
    }

    @Test
    void unavailableBankRefusesTheCallEvenIfModeChangedAfterTheInitialCheck() {
        injector.checkReachable(id);
        activate(FailureMode.BANQUE_INDISPONIBLE);

        assertThatThrownBy(() -> injector.disturb(id, () -> {
            throw new AssertionError("L'émetteur ne doit pas recevoir cette autorisation");
        })).isInstanceOf(ResourceAccessException.class).hasCauseInstanceOf(ConnectException.class);
        assertThatThrownBy(injector::checkReachable)
                .isInstanceOf(ResourceAccessException.class).hasCauseInstanceOf(ConnectException.class);
        verify(journal).record(id, "PANNE_SIMULEE", "BANQUE_INDISPONIBLE");
    }

    @Test
    void lostResponseDiscardsTheDecisionAfterSendingOnce() {
        activate(FailureMode.REPONSE_PERDUE);
        var calls = new AtomicInteger();

        assertThatThrownBy(() -> injector.disturb(id, () -> {
            calls.incrementAndGet();
            return answer;
        })).isInstanceOf(ResourceAccessException.class).hasCauseInstanceOf(HttpTimeoutException.class);

        assertThat(calls).hasValue(1);
        verify(journal).record(id, "PANNE_SIMULEE", "REPONSE_PERDUE");
    }

    @Test
    void duplicateModeSendsTheSameAuthorizationTwice() {
        activate(FailureMode.MESSAGE_DUPLIQUE);
        var calls = new AtomicInteger();

        assertThat(injector.disturb(id, () -> {
            calls.incrementAndGet();
            return answer;
        })).isEqualTo(answer);

        assertThat(calls).hasValue(2);
        verify(journal).record(id, "MESSAGE_DUPLIQUE", "2 envois, 2 réponses identiques");
    }

    private void activate(FailureMode mode) {
        failures.change(mode, Duration.ofMinutes(1), "teacher-test");
    }
}

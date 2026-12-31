package com.bankati.switching.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import com.bankati.switching.client.IssuerClient;
import com.bankati.switching.client.Outcome;
import com.bankati.switching.client.TokenizationClient;
import com.bankati.switching.domain.BinRoute;
import com.bankati.switching.domain.CancellationReason;
import com.bankati.switching.domain.Channel;
import com.bankati.switching.domain.Reversal;
import com.bankati.switching.domain.SwitchTransaction;
import com.bankati.switching.domain.TransactionStatus;
import com.bankati.switching.dto.AuthorizationRequest;
import com.bankati.switching.dto.CancellationRequest;
import com.bankati.switching.dto.CancellationResponse;
import com.bankati.switching.dto.CardPayment;
import com.bankati.switching.dto.Merchant;
import com.bankati.switching.repository.BinRouteRepository;
import com.bankati.switching.repository.ReversalRepository;
import com.bankati.switching.repository.SettlementOperationRepository;
import com.bankati.switching.repository.SwitchTransactionRepository;
import com.bankati.switching.repository.TransactionEventRepository;

import io.micrometer.observation.ObservationRegistry;

class ReversalServiceTest {

    @Test
    void uncertainAuthorizationQueuesAndSendsTheOriginalReversalWithoutResendingThePayment() {
        var request = new AuthorizationRequest(UUID.randomUUID(), 19990L, "MAD", Channel.TERMINAL,
                new Merchant(UUID.randomUUID(), "Boutique test", "MA"),
                new CardPayment("9999011234560011", YearMonth.of(2030, 5), "123"), Instant.now());
        UUID id = request.transactionId();

        var pending = new AtomicReference<SwitchTransaction>();
        var transactions = mock(SwitchTransactionRepository.class);
        when(transactions.save(any(SwitchTransaction.class))).thenAnswer(call -> {
            SwitchTransaction saved = call.getArgument(0);
            pending.set(saved);
            return saved;
        });
        when(transactions.findById(id)).thenAnswer(call -> Optional.ofNullable(pending.get()));
        when(transactions.findByIdForUpdate(id)).thenAnswer(call -> Optional.ofNullable(pending.get()));

        var queued = new AtomicReference<Reversal>();
        var reversals = mock(ReversalRepository.class);
        when(reversals.save(any(Reversal.class))).thenAnswer(call -> {
            Reversal saved = call.getArgument(0);
            queued.set(saved);
            return saved;
        });
        when(reversals.findByIdForUpdate(id)).thenAnswer(call -> Optional.ofNullable(queued.get()));
        when(reversals.findDue(any(Instant.class), any())).thenReturn(List.of(id));

        var journal = new TransactionJournal(transactions, mock(TransactionEventRepository.class), reversals);
        var routes = mock(BinRouteRepository.class);
        var route = mock(BinRoute.class);
        when(route.getIssuerCode()).thenReturn("issuer-demo");
        when(routes.existsById("999901")).thenReturn(true);
        when(routes.findById("999901")).thenReturn(Optional.of(route));
        var issuer = mock(IssuerClient.class);
        when(issuer.authorize("issuer-demo", request)).thenReturn(new Outcome.Unknown<>("délai dépassé"));
        var relay = new PaymentRelay(journal, mock(FraudRules.class), routes, issuer,
                mock(CardFingerprint.class), mock(TokenizationClient.class));
        var store = new ReversalStore(transactions, reversals, mock(SettlementOperationRepository.class), journal);
        var worker = new ReversalService(store, journal, relay, issuer, ObservationRegistry.NOOP);

        assertThat(relay.authorize(request)).isEmpty();
        assertThat(pending.get().getStatus()).isEqualTo(TransactionStatus.EN_ATTENTE);
        Reversal reversal = queued.get();
        assertThat(reversal).isNotNull();
        assertThat(reversal.getTransactionId()).isEqualTo(id);
        assertThat(reversal.getReason()).isEqualTo(CancellationReason.TIMEOUT);

        when(issuer.cancel(eq("issuer-demo"), any(CancellationRequest.class)))
                .thenReturn(new Outcome.Answered<>(
                        new CancellationResponse(UUID.randomUUID(), TransactionStatus.ANNULEE, null, true)))
                .thenReturn(new Outcome.Answered<>(
                        new CancellationResponse(id, TransactionStatus.ANNULEE, null, true)));
        worker.sendDue();
        assertThat(pending.get().getStatus()).isEqualTo(TransactionStatus.EN_ATTENTE);
        assertThat(reversal.isConfirmed()).isFalse();
        assertThat(reversal.getAttempts()).isEqualTo(1);

        // The next scheduled run takes the persisted reversal after its retry delay.
        ReflectionTestUtils.setField(reversal, "nextAttemptAt", Instant.EPOCH);
        worker.sendDue();
        worker.sendDue();
        assertThat(pending.get().getStatus()).isEqualTo(TransactionStatus.ANNULEE);
        assertThat(reversal.isConfirmed()).isTrue();
        assertThat(reversal.getAttempts()).isEqualTo(2);
        verify(issuer).authorize("issuer-demo", request);
        var sent = ArgumentCaptor.forClass(CancellationRequest.class);
        verify(issuer, times(2)).cancel(eq("issuer-demo"), sent.capture());
        assertThat(sent.getAllValues()).containsExactly(
                new CancellationRequest(id, CancellationReason.TIMEOUT, reversal.getCreatedAt()),
                new CancellationRequest(id, CancellationReason.TIMEOUT, reversal.getCreatedAt()));
        verifyNoMoreInteractions(issuer);
    }
}

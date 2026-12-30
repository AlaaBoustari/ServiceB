package com.bankati.switching.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.bankati.switching.domain.Channel;
import com.bankati.switching.domain.Money;
import com.bankati.switching.domain.RefusalCode;
import com.bankati.switching.domain.SwitchTransaction;
import com.bankati.switching.domain.TransactionEvent;
import com.bankati.switching.domain.TransactionStatus;
import com.bankati.switching.dto.AuthorizationResponse;
import com.bankati.switching.repository.ReversalRepository;
import com.bankati.switching.repository.SwitchTransactionRepository;
import com.bankati.switching.repository.TransactionEventRepository;

class TransactionJournalTest {
    @Test
    void journalsTheOriginalIdAndOnlyTheMaskedCardNumber() {
        var transactions = mock(SwitchTransactionRepository.class);
        var events = mock(TransactionEventRepository.class);
        var journal = new TransactionJournal(transactions, events, mock(ReversalRepository.class));
        var id = UUID.randomUUID();
        var transaction = new SwitchTransaction(id, "request-hash", Money.fromCents(19990), "MAD",
                Channel.TERMINAL, UUID.randomUUID(), "Boutique test", "MA", false);
        transaction.cardKnown("9999011234560011", "card-fingerprint");
        when(transactions.save(any(SwitchTransaction.class))).thenAnswer(call -> call.getArgument(0));
        when(transactions.findByIdForUpdate(id)).thenReturn(Optional.of(transaction));

        assertThat(journal.register(transaction).getMaskedPan()).isEqualTo("999901******0011");
        verify(transactions).findById(id);
        verify(transactions).save(transaction);

        var decision = new AuthorizationResponse(id, TransactionStatus.REFUSEE, RefusalCode.SOLDE_INSUFFISANT,
                null, "999901******0011", Instant.parse("2026-12-22T14:01:00Z"));
        assertThat(AuthorizationResponse.of(journal.decided(id, decision))).isEqualTo(decision);

        var captured = ArgumentCaptor.forClass(TransactionEvent.class);
        verify(events, times(2)).save(captured.capture());
        assertThat(captured.getAllValues()).extracting(TransactionEvent::getTransactionId).containsOnly(id);
        assertThat(captured.getAllValues()).extracting(TransactionEvent::getType)
                .containsExactly("RECUE", "REFUSEE");
        assertThat(captured.getAllValues()).extracting(TransactionEvent::getDetail)
                .containsExactly("999901******0011", "SOLDE_INSUFFISANT");
    }
}

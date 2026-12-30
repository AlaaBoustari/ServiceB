package com.bankati.switching.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.bankati.switching.domain.Money;
import com.bankati.switching.domain.SwitchTransaction;
import com.bankati.switching.domain.TransactionEvent;
import com.bankati.switching.dto.JournalEntry;
import com.bankati.switching.repository.SwitchTransactionRepository;
import com.bankati.switching.repository.TransactionEventRepository;

@Service
@Transactional(readOnly = true)
public class JournalReader {

    private static final Limit LATEST = Limit.of(20);

    private final SwitchTransactionRepository transactions;
    private final TransactionEventRepository events;

    public JournalReader(SwitchTransactionRepository transactions, TransactionEventRepository events) {
        this.transactions = transactions;
        this.events = events;
    }

    public List<JournalEntry> latest() {
        List<SwitchTransaction> latest = transactions.findByOrderByCreatedAtDesc(LATEST);
        // Une seule requête pour toutes les étapes, au lieu d'une par transaction.
        Map<UUID, List<JournalEntry.Step>> steps = events
                .findByTransactionIdInOrderById(latest.stream().map(SwitchTransaction::getId).toList()).stream()
                .collect(Collectors.groupingBy(TransactionEvent::getTransactionId, Collectors.mapping(
                        e -> new JournalEntry.Step(e.getCreatedAt(), e.getType(), e.getDetail()), Collectors.toList())));
        return latest.stream()
                .map(t -> new JournalEntry(t.getId(), t.getStatus(), t.getRefusalCode(),
                        t.getAmount() == null ? null : Money.toCents(t.getAmount()), t.getChannel(),
                        t.getMerchantName(), t.getMaskedPan(), t.getCreatedAt(),
                        steps.getOrDefault(t.getId(), List.of())))
                .toList();
    }
}

package com.bankati.switching.service;

import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.bankati.switching.client.IssuerClient;
import com.bankati.switching.client.Outcome;
import com.bankati.switching.client.SettlementAnswer;
import com.bankati.switching.config.CorrelationIdFilter;
import com.bankati.switching.domain.Money;
import com.bankati.switching.domain.SettlementOperation;
import com.bankati.switching.domain.SwitchTransaction;
import com.bankati.switching.dto.CaptureRequest;
import com.bankati.switching.dto.CaptureResponse;
import com.bankati.switching.dto.RefundRequest;
import com.bankati.switching.dto.RefundResponse;
import com.bankati.switching.dto.TransactionView;
import com.bankati.switching.exception.BusinessException;

/**
 * Transmet les captures et les remboursements à la banque, et les renvoie jusqu'à confirmation.
 * C'est sans danger : la banque reconnaît une opération déjà faite et renvoie la même réponse.
 */
@Service
public class SettlementService {

    private static final Logger log = LoggerFactory.getLogger(SettlementService.class);

    private final SettlementStore store;
    private final TransactionJournal journal;
    private final PaymentRelay relay;
    private final IssuerClient issuerClient;

    public SettlementService(SettlementStore store, TransactionJournal journal, PaymentRelay relay,
                             IssuerClient issuerClient) {
        this.store = store;
        this.journal = journal;
        this.relay = relay;
        this.issuerClient = issuerClient;
    }

    /** Vide si la banque n'a pas encore confirmé : l'opération est acceptée et sera renvoyée. */
    public Optional<CaptureResponse> capture(CaptureRequest request) {
        SettlementOperation operation = sendNow(
                store.requestCapture(request.transactionId(), Money.fromCents(request.amount())));
        return result(operation).map(t -> new CaptureResponse(t.transactionId(), t.status(), operation.getClearingDate()));
    }

    public Optional<RefundResponse> refund(RefundRequest request) {
        SettlementOperation requested;
        try {
            requested = store.requestRefund(request.refundId(), request.transactionId(),
                    Money.fromCents(request.amount()));
        } catch (DataIntegrityViolationException ex) {
            throw BusinessException.conflict("IDEMPOTENCY_CONFLICT", "Remboursement déjà reçu avec un contenu différent");
        }
        SettlementOperation operation = sendNow(requested);
        return result(operation).map(t -> new RefundResponse(operation.getId(), t.transactionId(), t.status(),
                t.refundedTotal(), operation.getClearingDate()));
    }

    private Optional<TransactionView> result(SettlementOperation operation) {
        return switch (operation.getStatus()) {
            case EN_ATTENTE -> Optional.empty();
            case EFFECTUE -> Optional.of(store.view(operation.getTransactionId()));
            case REFUSE -> throw BusinessException.conflict("INVALID_TRANSITION", "Opération refusée par la banque");
        };
    }

    private SettlementOperation sendNow(SettlementOperation operation) {
        if (!operation.isPending()) {
            return operation;
        }
        send(operation.getId());
        return store.get(operation.getId());
    }

    @Scheduled(fixedDelay = 1000)
    public void sendDue() {
        for (UUID id : store.due()) {
            MDC.put(CorrelationIdFilter.MDC_KEY, UUID.randomUUID().toString());
            try {
                send(id);
            } catch (RuntimeException ex) {
                // Une opération en erreur ne doit pas bloquer les suivantes.
                log.error("Opération {} non envoyée, nouvel essai plus tard", id, ex);
            } finally {
                MDC.clear();
            }
        }
    }

    private void send(UUID id) {
        SettlementOperation o = store.startSending(id).orElse(null);
        if (o == null) {
            return;
        }
        MDC.put("transactionId", o.getTransactionId().toString());
        SwitchTransaction t = journal.find(o.getTransactionId()).orElseThrow();
        String issuer = relay.issuerOf(t);
        long amount = Money.toCents(o.getAmount());
        Outcome<SettlementAnswer> outcome = switch (o.getType()) {
            case CAPTURE -> issuerClient.capture(issuer, new CaptureRequest(t.getId(), amount, t.getCurrency(),
                    o.getClearingDate(), o.getCreatedAt()));
            case REMBOURSEMENT -> issuerClient.refund(issuer, new RefundRequest(o.getId(), t.getId(), amount,
                    t.getCurrency(), o.getClearingDate(), o.getCreatedAt()));
        };
        switch (outcome) {
            case Outcome.Answered<SettlementAnswer>(SettlementAnswer answer) -> store.answered(id, t.getId(), answer);
            case Outcome.NotSent<SettlementAnswer>(String reason) -> store.failed(id, reason);
            case Outcome.Unknown<SettlementAnswer>(String reason) -> store.failed(id, reason);
        }
    }
}

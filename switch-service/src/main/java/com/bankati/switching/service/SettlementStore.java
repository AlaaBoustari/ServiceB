package com.bankati.switching.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.bankati.switching.clearing.ClearingCalendarRepository;
import com.bankati.switching.client.SettlementAnswer;
import com.bankati.switching.domain.OperationStatus;
import com.bankati.switching.domain.OperationType;
import com.bankati.switching.domain.SettlementOperation;
import com.bankati.switching.domain.SwitchTransaction;
import com.bankati.switching.domain.TransactionStatus;
import com.bankati.switching.dto.TransactionView;
import com.bankati.switching.exception.BusinessException;
import com.bankati.switching.repository.ReversalRepository;
import com.bankati.switching.repository.SettlementOperationRepository;
import com.bankati.switching.repository.SwitchTransactionRepository;

/**
 * Captures et remboursements enregistrés en base. Transactions courtes, sans appel réseau.
 * Ordre des verrous, partout le même : la transaction, puis l'opération, puis le calendrier.
 */
@Component
public class SettlementStore {

    private static final Logger log = LoggerFactory.getLogger(SettlementStore.class);
    /** Au-delà, les essais sont dans les logs seulement : le journal ne grossit pas pendant une longue panne. */
    private static final int ATTEMPTS_IN_JOURNAL = 5;
    private static final Limit BATCH = Limit.of(20);

    private final SwitchTransactionRepository transactions;
    private final SettlementOperationRepository operations;
    private final ReversalRepository reversals;
    private final ClearingCalendarRepository calendar;
    private final TransactionJournal journal;

    public SettlementStore(SwitchTransactionRepository transactions, SettlementOperationRepository operations,
                           ReversalRepository reversals, ClearingCalendarRepository calendar,
                           TransactionJournal journal) {
        this.transactions = transactions;
        this.operations = operations;
        this.reversals = reversals;
        this.calendar = calendar;
        this.journal = journal;
    }

    @Transactional
    public SettlementOperation requestCapture(UUID transactionId, BigDecimal amount) {
        SwitchTransaction t = locked(transactionId);
        SettlementOperation existing = operations.findById(transactionId).orElse(null);
        boolean capturable = t.getStatus() == TransactionStatus.AUTORISEE && !reversals.existsById(transactionId);
        if (existing == null && !capturable) {
            throw invalidTransition("Seul un paiement autorisé et non annulé peut être capturé");
        }
        if (t.getAmount().compareTo(amount) != 0) {
            throw BusinessException.unprocessable("AMOUNT_MISMATCH", "Montant différent du montant autorisé");
        }
        return existing != null ? existing
                : open(SettlementOperation.capture(transactionId, amount, openDate()), "CAPTURE_DEMANDEE");
    }

    @Transactional
    public SettlementOperation requestRefund(UUID refundId, UUID transactionId, BigDecimal amount) {
        SwitchTransaction t = locked(transactionId);
        SettlementOperation existing = operations.findById(refundId).orElse(null);
        if (existing != null) {
            if (!existing.isSameRefund(transactionId, amount)) {
                throw BusinessException.conflict("IDEMPOTENCY_CONFLICT",
                        "Remboursement déjà reçu avec un contenu différent");
            }
            return existing;
        }
        if (t.getStatus() != TransactionStatus.CAPTUREE && t.getStatus() != TransactionStatus.REMBOURSEE) {
            throw invalidTransition("Seul un paiement capturé peut être remboursé");
        }
        // Les remboursements en attente comptent aussi : sinon, deux demandes rapides dépasseraient le total.
        if (refunded(transactionId, false).add(amount).compareTo(t.getAmount()) > 0) {
            throw BusinessException.unprocessable("REFUND_LIMIT_EXCEEDED",
                    "Le total remboursé dépasserait le montant capturé");
        }
        return open(SettlementOperation.refund(refundId, transactionId, amount, openDate()), "REMBOURSEMENT_DEMANDE");
    }

    /** Le verrou partagé empêche la clôture de passer entre la lecture de la date et l'enregistrement. */
    private LocalDate openDate() {
        return calendar.findForShare().getOpenDate();
    }

    private SettlementOperation open(SettlementOperation operation, String eventType) {
        operations.save(operation);
        journal.record(operation.getTransactionId(), eventType,
                "%s DH, journée du %s".formatted(operation.getAmount(), operation.getClearingDate()));
        return operation;
    }

    @Transactional(readOnly = true)
    public List<UUID> due() {
        return operations.findDue(Instant.now(), BATCH);
    }

    /** Vide si l'opération est terminée, pas encore à renvoyer, ou en cours d'envoi ailleurs. */
    @Transactional
    public Optional<SettlementOperation> startSending(UUID id) {
        Optional<SettlementOperation> due = operations.findByIdForUpdate(id).filter(o -> o.isDue(Instant.now()));
        due.ifPresent(SettlementOperation::sending);
        return due;
    }

    @Transactional
    public void failed(UUID id, String reason) {
        SettlementOperation operation = operations.findByIdForUpdate(id).orElseThrow();
        if (!operation.isPending()) {
            return;
        }
        operation.failed();
        String detail = "essai %d : %s".formatted(operation.getAttempts(), reason);
        if (operation.getAttempts() <= ATTEMPTS_IN_JOURNAL) {
            journal.record(operation.getTransactionId(), operation.getType() + "_SANS_REPONSE", detail);
        } else {
            log.warn("{} sans réponse, {}", operation.getType(), detail);
        }
    }

    @Transactional
    public void answered(UUID id, UUID transactionId, SettlementAnswer answer) {
        SwitchTransaction t = locked(transactionId);
        SettlementOperation operation = operations.findByIdForUpdate(id).orElseThrow();
        if (!operation.isPending()) {
            return;
        }
        if (!answer.accepted()) {
            operation.refused();
            journal.record(transactionId, operation.getType() + "_REFUSEE", "la banque refuse : " + answer.reason());
            return;
        }
        operation.done();
        if (operation.getType() == OperationType.CAPTURE) {
            t.capture();
            journal.record(transactionId, "CAPTUREE", "confirmée : le compte du client est débité");
            return;
        }
        operations.flush();
        BigDecimal total = refunded(transactionId, true);
        journal.record(transactionId, "REMBOURSEMENT_EFFECTUE",
                "%s DH, total remboursé %s DH".formatted(operation.getAmount(), total));
        if (total.compareTo(t.getAmount()) == 0) {
            t.fullyRefunded();
            journal.record(transactionId, "REMBOURSEE", null);
        }
    }

    @Transactional(readOnly = true)
    public SettlementOperation get(UUID id) {
        return operations.findById(id).orElseThrow();
    }

    @Transactional(readOnly = true)
    public TransactionView view(UUID transactionId) {
        SwitchTransaction t = transactions.findById(transactionId).orElseThrow(BusinessException::unknownTransaction);
        return TransactionView.of(t, operations.findByTransactionIdOrderByCreatedAt(transactionId));
    }

    private BigDecimal refunded(UUID transactionId, boolean confirmedOnly) {
        return operations.findByTransactionIdOrderByCreatedAt(transactionId).stream()
                .filter(o -> o.getType() == OperationType.REMBOURSEMENT)
                .filter(o -> o.getStatus() == OperationStatus.EFFECTUE || !confirmedOnly && o.isPending())
                .map(SettlementOperation::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private SwitchTransaction locked(UUID transactionId) {
        return transactions.findByIdForUpdate(transactionId).orElseThrow(BusinessException::unknownTransaction);
    }

    private static BusinessException invalidTransition(String message) {
        return BusinessException.conflict("INVALID_TRANSITION", message);
    }
}

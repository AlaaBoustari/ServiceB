package com.bankati.switching.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.bankati.switching.domain.CancellationReason;
import com.bankati.switching.domain.Reversal;
import com.bankati.switching.domain.SwitchTransaction;
import com.bankati.switching.dto.CancellationResponse;
import com.bankati.switching.exception.BusinessException;
import com.bankati.switching.repository.ReversalRepository;
import com.bankati.switching.repository.SettlementOperationRepository;
import com.bankati.switching.repository.SwitchTransactionRepository;

/**
 * Annulations enregistrées en base. Transactions courtes, sans appel réseau.
 */
@Component
public class ReversalStore {

    private static final Logger log = LoggerFactory.getLogger(ReversalStore.class);
    /** Au-delà, les essais sont dans les logs seulement : le journal ne grossit pas pendant une longue panne. */
    private static final int ATTEMPTS_IN_JOURNAL = 5;
    /** Plus long que le temps maximum d'un aller-retour avec la banque. */
    private static final Duration INTERRUPTED_AFTER = Duration.ofSeconds(15);
    private static final int BATCH = 20;

    private final SwitchTransactionRepository transactions;
    private final ReversalRepository reversals;
    private final SettlementOperationRepository operations;
    private final TransactionJournal journal;

    public ReversalStore(SwitchTransactionRepository transactions, ReversalRepository reversals,
                         SettlementOperationRepository operations, TransactionJournal journal) {
        this.transactions = transactions;
        this.reversals = reversals;
        this.operations = operations;
        this.journal = journal;
    }

    /** Annulation demandée par A. Si la transaction n'est pas terminée au retour, la banque doit être prévenue. */
    @Transactional
    public SwitchTransaction request(UUID id, CancellationReason reason) {
        SwitchTransaction t = transactions.findByIdForUpdate(id).orElse(null);
        if (t == null) {
            t = transactions.save(SwitchTransaction.cancelledBeforeRequest(id));
            journal.record(id, "ANNULEE", reason + " : annulation reçue avant la demande");
            return t;
        }
        if (operations.existsById(id)) {
            throw BusinessException.conflict("INVALID_TRANSITION", "Capture déjà demandée : il faut rembourser");
        }
        switch (t.getStatus()) {
            case EN_ATTENTE, AUTORISEE -> {
                if (t.isPending() && t.getAuthorizationRequestedAt() == null) {
                    t.cancel(Instant.now());
                    journal.record(id, "ANNULEE", reason + " : aucune autorisation n'était partie vers la banque");
                } else {
                    journal.openReversal(id, reason);
                }
            }
            case REFUSEE, ANNULEE -> log.info("Annulation sans effet : transaction déjà {}", t.getStatus());
            case CAPTUREE, REMBOURSEE -> throw BusinessException.conflict("INVALID_TRANSITION",
                    "Paiement déjà capturé : il faut le rembourser");
        }
        return t;
    }

    @Transactional(readOnly = true)
    public List<UUID> due() {
        return reversals.findDue(Instant.now(), Limit.of(BATCH));
    }

    /** Vide si l'annulation est confirmée, pas encore à renvoyer, ou en cours d'envoi ailleurs. */
    @Transactional
    public Optional<Reversal> startSending(UUID id) {
        Optional<Reversal> due = reversals.findByIdForUpdate(id).filter(r -> r.isDue(Instant.now()));
        due.ifPresent(r -> {
            r.sending();
            traceAttempt(r, "ANNULATION_ENVOYEE", "essai " + r.getAttempts());
        });
        return due;
    }

    @Transactional
    public void failed(UUID id, String reason) {
        Reversal reversal = reversals.findByIdForUpdate(id).orElseThrow();
        if (!reversal.isConfirmed()) {
            reversal.failed();
            traceAttempt(reversal, "ANNULATION_SANS_REPONSE", reason);
        }
    }

    @Transactional
    public void confirmed(UUID id, CancellationResponse answer) {
        SwitchTransaction t = transactions.findByIdForUpdate(id).orElseThrow();
        Reversal reversal = reversals.findByIdForUpdate(id).orElseThrow();
        if (reversal.isConfirmed()) {
            return;
        }
        switch (answer.status()) {
            case ANNULEE -> {
                t.cancel(Instant.now());
                journal.record(id, "ANNULEE", answer.transactionKnown()
                        ? "confirmée : la banque ne réserve plus rien"
                        : "confirmée : la banque n'avait pas encore reçu la demande");
            }
            case REFUSEE -> {
                t.refuse(answer.refusalCode(), Instant.now());
                journal.record(id, "REFUSEE", answer.refusalCode() + " : la banque avait refusé, réponse perdue");
            }
            default -> throw new IllegalStateException("Réponse inattendue à une annulation : " + answer.status());
        }
        reversal.confirmed();
    }

    /**
     * B s'est arrêté entre l'envoi et la réponse : plus personne n'attend cette réponse.
     * Sans ce rattrapage, l'argent resterait réservé pour toujours.
     */
    @Transactional
    public void recoverInterrupted() {
        Instant before = Instant.now().minus(INTERRUPTED_AFTER);
        for (UUID id : transactions.findInterrupted(before, Limit.of(BATCH))) {
            journal.unknownResult(id, "le switch s'est arrêté avant la réponse");
        }
        for (UUID id : transactions.findNeverSent(before, Limit.of(BATCH))) {
            SwitchTransaction t = transactions.findByIdForUpdate(id).orElseThrow();
            if (t.isPending() && t.getAuthorizationRequestedAt() == null) {
                // La banque ne sait rien de ce paiement : pas besoin de la prévenir.
                t.cancel(Instant.now());
                journal.record(id, "ANNULEE", "le switch s'est arrêté avant d'appeler la banque");
            }
        }
    }

    private void traceAttempt(Reversal reversal, String type, String detail) {
        if (reversal.getAttempts() <= ATTEMPTS_IN_JOURNAL) {
            journal.record(reversal.getTransactionId(), type, detail);
        } else {
            log.warn("{} {} (essai {})", type, detail, reversal.getAttempts());
        }
    }
}

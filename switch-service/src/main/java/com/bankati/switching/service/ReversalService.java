package com.bankati.switching.service;

import java.util.UUID;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.bankati.switching.client.IssuerClient;
import com.bankati.switching.client.Outcome;
import com.bankati.switching.config.CorrelationIdFilter;
import com.bankati.switching.domain.Reversal;
import com.bankati.switching.domain.SwitchTransaction;
import com.bankati.switching.dto.CancellationRequest;
import com.bankati.switching.dto.CancellationResponse;

/**
 * Envoie les annulations à la banque et les renvoie jusqu'à confirmation.
 * C'est sans danger : annuler deux fois la même transaction ne libère l'argent qu'une fois.
 */
@Service
public class ReversalService {

    private static final Logger log = LoggerFactory.getLogger(ReversalService.class);

    private final ReversalStore store;
    private final TransactionJournal journal;
    private final PaymentRelay relay;
    private final IssuerClient issuerClient;
    private final ObservationRegistry observations;

    public ReversalService(ReversalStore store, TransactionJournal journal, PaymentRelay relay,
                           IssuerClient issuerClient, ObservationRegistry observations) {
        this.store = store;
        this.journal = journal;
        this.relay = relay;
        this.issuerClient = issuerClient;
        this.observations = observations;
    }

    /** Demande de A. Un premier envoi est tenté tout de suite, la tâche planifiée prend la suite si besoin. */
    public CancellationResponse cancel(CancellationRequest request) {
        SwitchTransaction t = register(request);
        if (!t.isFinal()) {
            send(t.getId());
            t = journal.find(t.getId()).orElseThrow();
        }
        return CancellationResponse.of(t);
    }

    private SwitchTransaction register(CancellationRequest request) {
        try {
            return store.request(request.transactionId(), request.reason());
        } catch (DataIntegrityViolationException ex) {
            // La demande a été enregistrée au même instant. Elle existe maintenant : on l'annule normalement.
            return store.request(request.transactionId(), request.reason());
        }
    }

    @Scheduled(fixedDelay = 1000)
    public void sendDue() {
        for (UUID id : store.due()) {
            MDC.put(CorrelationIdFilter.MDC_KEY, UUID.randomUUID().toString());
            MDC.put("transactionId", id.toString());
            try {
                Observation.createNotStarted("cartati.reversal", observations)
                        .highCardinalityKeyValue("cartati.transaction_id", id.toString())
                        .observe(() -> send(id));
            } catch (RuntimeException ex) {
                // Une annulation en erreur ne doit pas bloquer les suivantes.
                log.error("Annulation non envoyée, nouvel essai plus tard", ex);
            } finally {
                MDC.clear();
            }
        }
    }

    @Scheduled(fixedDelay = 5000)
    public void recoverInterrupted() {
        store.recoverInterrupted();
    }

    private void send(UUID id) {
        Reversal reversal = store.startSending(id).orElse(null);
        if (reversal == null) {
            return;
        }
        SwitchTransaction t = journal.find(id).orElseThrow();
        switch (issuerClient.cancel(relay.issuerOf(t),
                new CancellationRequest(id, reversal.getReason(), reversal.getCreatedAt()))) {
            case Outcome.Answered<CancellationResponse>(CancellationResponse answer) -> {
                if (id.equals(answer.transactionId())) {
                    store.confirmed(id, answer);
                } else {
                    store.failed(id, "confirmation reçue pour une autre transaction");
                }
            }
            case Outcome.NotSent<CancellationResponse>(String reason) -> store.failed(id, reason);
            case Outcome.Unknown<CancellationResponse>(String reason) -> store.failed(id, reason);
        }
    }
}

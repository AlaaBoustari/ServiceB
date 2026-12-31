package com.bankati.switching.failure;

import java.net.ConnectException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;

import com.bankati.switching.client.IssuerProperties;
import com.bankati.switching.dto.AuthorizationResponse;
import com.bankati.switching.service.TransactionJournal;

/**
 * Provoque les pannes choisies par l'enseignant.
 *
 * Il lance les mêmes exceptions qu'une vraie panne réseau. Le reste du code ne sait donc pas
 * que la panne est simulée : on démontre le vrai comportement, pas un comportement spécial.
 */
@Component
public class FailureInjector {

    /** Retard ajouté après la fin de notre attente, en BANQUE_LENTE. */
    private static final Duration EXTRA_DELAY = Duration.ofSeconds(3);

    private final FailureSwitch failures;
    private final TransactionJournal journal;
    private final Duration patience;
    private final Executor background = Executors.newVirtualThreadPerTaskExecutor();

    public FailureInjector(FailureSwitch failures, TransactionJournal journal, IssuerProperties issuers) {
        this.failures = failures;
        this.journal = journal;
        this.patience = issuers.readTimeout();
    }

    /** À appeler avant d'envoyer un paiement. */
    public void checkReachable(UUID transactionId) {
        if (failures.current().mode() == FailureMode.BANQUE_INDISPONIBLE) {
            throw unavailable(transactionId);
        }
    }

    /** Une banque indisponible ne reçoit pas non plus les annulations. */
    public void checkReachable() {
        if (failures.current().mode() == FailureMode.BANQUE_INDISPONIBLE) {
            throw unavailable();
        }
    }

    /** Les trois autres pannes touchent l'autorisation : c'est le seul moment où l'argent est réservé. */
    public AuthorizationResponse disturb(UUID transactionId, Supplier<AuthorizationResponse> send) {
        FailureMode mode = failures.current().mode();
        return switch (mode) {
            case AUCUNE -> send.get();
            case BANQUE_INDISPONIBLE -> throw unavailable(transactionId);
            case BANQUE_LENTE -> {
                trace(transactionId, mode);
                sendLate(transactionId, inSameContext(send));
                pause(patience);
                throw new ResourceAccessException("Panne simulée", new HttpTimeoutException("banque trop lente"));
            }
            case REPONSE_PERDUE -> {
                trace(transactionId, mode);
                send.get();
                throw new ResourceAccessException("Panne simulée", new HttpTimeoutException("réponse perdue"));
            }
            case MESSAGE_DUPLIQUE -> {
                trace(transactionId, mode);
                yield sendTwice(transactionId, send);
            }
        };
    }

    private void sendLate(UUID transactionId, Supplier<AuthorizationResponse> send) {
        Executor later = CompletableFuture.delayedExecutor(
                patience.plus(EXTRA_DELAY).toMillis(), TimeUnit.MILLISECONDS, background);
        CompletableFuture.supplyAsync(send, later).whenComplete((answer, error) ->
                journal.record(transactionId, "DEMANDE_TARDIVE", error == null
                        ? "la banque l'a reçue après l'annulation, réponse " + answer.status()
                        : "la banque n'a pas répondu"));
    }

    private AuthorizationResponse sendTwice(UUID transactionId, Supplier<AuthorizationResponse> send) {
        CompletableFuture<AuthorizationResponse> copy =
                CompletableFuture.supplyAsync(inSameContext(send), background);
        AuthorizationResponse answer = send.get();
        AuthorizationResponse second = copy.completeOnTimeout(null, 2, TimeUnit.SECONDS).exceptionally(e -> null).join();
        journal.record(transactionId, "MESSAGE_DUPLIQUE", second == null ? "2 envois, 1 seule réponse reçue"
                : sameDecision(answer, second) ? "2 envois, 2 réponses identiques"
                : "2 envois, RÉPONSES DIFFÉRENTES");
        return answer;
    }

    private static boolean sameDecision(AuthorizationResponse a, AuthorizationResponse b) {
        return a.status() == b.status() && a.refusalCode() == b.refusalCode()
                && Objects.equals(a.authorizationCode(), b.authorizationCode())
                && Objects.equals(a.decidedAt(), b.decidedAt());
    }

    private void trace(UUID transactionId, FailureMode mode) {
        journal.record(transactionId, "PANNE_SIMULEE", mode.name());
    }

    private ResourceAccessException unavailable(UUID transactionId) {
        trace(transactionId, FailureMode.BANQUE_INDISPONIBLE);
        return unavailable();
    }

    private static ResourceAccessException unavailable() {
        return new ResourceAccessException("Panne simulée", new ConnectException("banque indisponible"));
    }

    /** Un autre thread n'a pas les identifiants de log de la requête : on les lui copie. */
    private static <T> Supplier<T> inSameContext(Supplier<T> action) {
        Map<String, String> context = MDC.getCopyOfContextMap();
        return () -> {
            if (context != null) {
                MDC.setContextMap(context);
            }
            return action.get();
        };
    }

    private static void pause(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}

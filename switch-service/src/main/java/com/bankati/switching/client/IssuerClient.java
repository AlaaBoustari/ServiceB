package com.bankati.switching.client;

import java.net.ConnectException;
import java.net.http.HttpConnectTimeoutException;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.bankati.switching.domain.TransactionStatus;
import com.bankati.switching.dto.AuthenticationRequest;
import com.bankati.switching.dto.AuthenticationResponse;
import com.bankati.switching.dto.AuthorizationRequest;
import com.bankati.switching.dto.AuthorizationResponse;
import com.bankati.switching.dto.CancellationRequest;
import com.bankati.switching.dto.CancellationResponse;
import com.bankati.switching.dto.CaptureRequest;
import com.bankati.switching.dto.RefundRequest;
import com.bankati.switching.dto.RefundResponse;
import com.bankati.switching.failure.FailureInjector;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;

/**
 * Appelle les banques émettrices (contracts/issuer-api.yaml).
 *
 * Un disjoncteur (circuit breaker) par banque : quand elle échoue trop souvent, on cesse de l'appeler
 * pendant 30 secondes. Les clients ont une réponse immédiate, et la banque peut se relever.
 */
@Component
public class IssuerClient {

    private static final Logger log = LoggerFactory.getLogger(IssuerClient.class);

    private static final String AUDIENCE = "issuer-service";

    private final Map<String, RestClient> issuers;
    private final ServiceTokenProvider tokens;
    private final CircuitBreakerRegistry breakers;
    private final FailureInjector failures;

    public IssuerClient(HttpClients httpClients, IssuerProperties properties, ServiceTokenProvider tokens,
                        CircuitBreakerRegistry breakers, FailureInjector failures) {
        this.issuers = properties.urls().entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey,
                e -> httpClients.create(e.getValue(), properties.connectTimeout(), properties.readTimeout())));
        this.tokens = tokens;
        this.breakers = breakers;
        this.failures = failures;
        issuers.keySet().forEach(issuer -> breakers.circuitBreaker(issuer).getEventPublisher()
                .onStateTransition(e -> log.warn("Disjoncteur de {} : {}", issuer, e.getStateTransition())));
    }

    public Outcome<AuthenticationResponse> authenticate(String issuerCode, AuthenticationRequest request) {
        return payment(issuerCode, request.transactionId(), token ->
                post(issuerCode, token, "/internal/authentications", request, AuthenticationResponse.class));
    }

    public Outcome<AuthorizationResponse> authorize(String issuerCode, AuthorizationRequest request) {
        return payment(issuerCode, request.transactionId(), token -> failures.disturb(request.transactionId(), () ->
                post(issuerCode, token, "/internal/authorizations", request, AuthorizationResponse.class)));
    }

    /**
     * Sans disjoncteur : une annulation doit toujours finir par passer, car l'argent du client est
     * peut-être bloqué. Ses renvois sont déjà espacés jusqu'à 60 secondes, elle ne surcharge pas la banque.
     */
    public Outcome<CancellationResponse> cancel(String issuerCode, CancellationRequest request) {
        return call(issuerCode, () -> {
            String token = serviceToken();
            failures.checkReachable();
            return post(issuerCode, token, "/internal/cancellations", request, CancellationResponse.class);
        });
    }

    /** Sans disjoncteur, comme une annulation : l'opération est déjà acceptée, elle doit finir par arriver. */
    public Outcome<SettlementAnswer> capture(String issuerCode, CaptureRequest request) {
        return settle(issuerCode, token -> {
            post(issuerCode, token, "/internal/captures", request, Map.class);
            return new SettlementAnswer(true, null);
        });
    }

    public Outcome<SettlementAnswer> refund(String issuerCode, RefundRequest request) {
        return settle(issuerCode, token -> {
            RefundResponse answer = post(issuerCode, token, "/internal/refunds", request, RefundResponse.class);
            if (answer == null || !request.refundId().equals(answer.refundId())
                    || !request.transactionId().equals(answer.transactionId())
                    || !request.clearingDate().equals(answer.clearingDate())
                    || answer.refundedTotal() < request.amount()
                    || (answer.transactionStatus() != TransactionStatus.CAPTUREE
                        && answer.transactionStatus() != TransactionStatus.REMBOURSEE)) {
                // Résultat incertain : le journal garde le refundId pour le prochain envoi.
                throw new RestClientException("Confirmation de remboursement invalide");
            }
            return new SettlementAnswer(true, null);
        });
    }

    /** 404, 409 et 422 sont des refus définitifs : renvoyer la même demande ne changerait rien. */
    private Outcome<SettlementAnswer> settle(String issuerCode, Function<String, SettlementAnswer> send) {
        return call(issuerCode, () -> {
            String token = serviceToken();
            failures.checkReachable();
            try {
                return send.apply(token);
            } catch (HttpClientErrorException.NotFound | HttpClientErrorException.Conflict
                     | HttpClientErrorException.UnprocessableEntity ex) {
                return new SettlementAnswer(false, "HTTP " + ex.getStatusCode().value());
            }
        });
    }

    private <T> Outcome<T> payment(String issuerCode, UUID transactionId, Function<String, T> send) {
        return call(issuerCode, () -> {
            CircuitBreaker breaker = breakers.circuitBreaker(issuerCode);
            if (!breaker.tryAcquirePermission()) {
                throw new CircuitOpenException();
            }
            String token;
            try {
                token = serviceToken();
            } catch (RuntimeException ex) {
                // Un échec chez user-service ne consomme pas un essai du disjoncteur de la banque.
                breaker.releasePermission();
                throw ex;
            }
            long start = breaker.getCurrentTimestamp();
            try {
                failures.checkReachable(transactionId);
                T response = send.apply(token);
                if (response == null) {
                    throw new RestClientException("Réponse vide de la banque");
                }
                breaker.onSuccess(breaker.getCurrentTimestamp() - start, breaker.getTimestampUnit());
                return response;
            } catch (HttpClientErrorException ex) {
                // La banque a répondu, même si elle rejette le message : elle n'est pas en panne.
                breaker.onSuccess(breaker.getCurrentTimestamp() - start, breaker.getTimestampUnit());
                throw ex;
            } catch (RuntimeException ex) {
                breaker.onError(breaker.getCurrentTimestamp() - start, breaker.getTimestampUnit(), ex);
                throw ex;
            }
        });
    }

    private <T> T post(String issuerCode, String token, String path, Object request, Class<T> responseType) {
        return issuers.get(issuerCode).post().uri(path)
                .headers(h -> h.setBearerAuth(token))
                .body(request)
                .retrieve()
                .body(responseType);
    }

    /** Traduit tout ce qui peut arriver sur le réseau en trois cas : répondu, jamais parti, inconnu. */
    private <T> Outcome<T> call(String issuerCode, Supplier<T> exchange) {
        if (!issuers.containsKey(issuerCode)) {
            return new Outcome.NotSent<>("aucune adresse configurée pour " + issuerCode);
        }
        try {
            T response = exchange.get();
            return response == null ? new Outcome.Unknown<>("réponse vide") : new Outcome.Answered<>(response);
        } catch (CircuitOpenException ex) {
            return new Outcome.NotSent<>("disjoncteur ouvert, la banque n'est pas appelée");
        } catch (ServiceTokenUnavailableException ex) {
            return new Outcome.NotSent<>("jeton de service indisponible");
        } catch (HttpClientErrorException ex) {
            if (ex.getStatusCode() == HttpStatus.CONFLICT) {
                return new Outcome.Unknown<>("conflit signalé par la banque");
            }
            // 400, 401, 403, 404 : la banque a rejeté le message sans le traiter. C'est une erreur de notre côté.
            log.error("Message rejeté par {} : HTTP {}", issuerCode, ex.getStatusCode().value());
            return new Outcome.NotSent<>("message rejeté, HTTP " + ex.getStatusCode().value());
        } catch (RestClientException ex) {
            return neverConnected(ex)
                    ? new Outcome.NotSent<>("connexion impossible")
                    : new Outcome.Unknown<>("pas de réponse exploitable (délai dépassé ou erreur 5xx)");
        }
    }

    private String serviceToken() {
        try {
            return tokens.get(AUDIENCE);
        } catch (RestClientException ex) {
            throw new ServiceTokenUnavailableException();
        }
    }

    private static boolean neverConnected(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConnectException || cause instanceof HttpConnectTimeoutException) {
                return true;
            }
        }
        return false;
    }

    private static final class CircuitOpenException extends RuntimeException {
    }

    private static final class ServiceTokenUnavailableException extends RuntimeException {
    }
}

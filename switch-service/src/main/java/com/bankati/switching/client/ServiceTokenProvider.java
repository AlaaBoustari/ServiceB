package com.bankati.switching.client;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryRegistry;

/**
 * Obtient un jeton de service auprès de user-service et le garde jusqu'à 30 secondes avant son expiration.
 * Un jeton ne sert que pour UN service appelé (audience) : il y en a donc un par destinataire.
 */
@Component
public class ServiceTokenProvider {

    private final RestClient userService;
    private final String clientId;
    private final String clientSecret;
    /** Réessayer est sans danger ici : aucun argent ne bouge. Une autorisation, elle, n'est jamais réessayée. */
    private final Retry retry;
    private final Map<String, CachedToken> tokens = new HashMap<>();

    public ServiceTokenProvider(HttpClients httpClients,
                                @Value("${bankati.user-service.url}") String url,
                                @Value("${bankati.service-client.id}") String clientId,
                                @Value("${bankati.service-client.secret}") String clientSecret,
                                RetryRegistry retries) {
        this.userService = httpClients.create(url, Duration.ofSeconds(1), Duration.ofSeconds(2));
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.retry = retries.retry("service-token");
    }

    public synchronized String get(String audience) {
        CachedToken cached = tokens.get(audience);
        if (cached == null || Instant.now().isAfter(cached.renewAt())) {
            TokenResponse response = retry.executeSupplier(() -> fetch(audience));
            cached = new CachedToken(response.accessToken(), Instant.now().plusSeconds(response.expiresIn() - 30));
            tokens.put(audience, cached);
        }
        return cached.value();
    }

    private TokenResponse fetch(String audience) {
        return userService.post().uri("/api/auth/service-token")
                .body(Map.of("clientId", clientId, "clientSecret", clientSecret, "audience", audience))
                .retrieve()
                .body(TokenResponse.class);
    }

    private record CachedToken(String value, Instant renewAt) {

        @Override
        public String toString() {
            return "CachedToken[masqué]";
        }
    }

    private record TokenResponse(String accessToken, String tokenType, long expiresIn) {

        @Override
        public String toString() {
            return "TokenResponse[masqué]";
        }
    }
}

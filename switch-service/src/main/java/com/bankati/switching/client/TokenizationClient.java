package com.bankati.switching.client;

import java.time.Duration;
import java.time.YearMonth;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.bankati.switching.dto.PaymentMethod;
import com.bankati.switching.dto.WalletPayment;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Convertit le jeton d'un téléphone en numéro de carte (contracts/tokenization-api.yaml).
 * Aucun argent ne bouge à cette étape : sans réponse, le paiement est simplement refusé.
 */
@Component
public class TokenizationClient {

    private static final Logger log = LoggerFactory.getLogger(TokenizationClient.class);
    private static final String AUDIENCE = "tokenization-service";

    private final RestClient tokenizationService;
    private final ServiceTokenProvider tokens;

    public TokenizationClient(HttpClients httpClients, ServiceTokenProvider tokens,
                              @Value("${bankati.tokenization.url}") String url) {
        // Délais courts : A attend 8 secondes au total, et la banque peut en prendre 6.
        this.tokenizationService = httpClients.create(url, Duration.ofMillis(500), Duration.ofSeconds(1));
        this.tokens = tokens;
    }

    /** Vide si le service ne répond pas. */
    public Optional<Resolution> resolve(UUID transactionId, WalletPayment payment) {
        try {
            return Optional.ofNullable(tokenizationService.post().uri("/internal/tokens/resolutions")
                    .headers(h -> h.setBearerAuth(tokens.get(AUDIENCE)))
                    .body(new ResolutionRequest(transactionId, payment))
                    .retrieve()
                    .body(Resolution.class));
        } catch (RestClientException ex) {
            // Le type seulement : le message d'erreur pourrait contenir la réponse, donc un numéro de carte.
            log.warn("Service de jetons injoignable ou en erreur : {}", ex.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private record ResolutionRequest(UUID transactionId, PaymentMethod payment) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Resolution(boolean valid, String reason, String pan, YearMonth expiry) {

        @Override
        public String toString() {
            return "Resolution[valid=" + valid + ", reason=" + reason + "]";
        }
    }
}

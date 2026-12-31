package com.bankati.switching.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import com.bankati.switching.domain.CancellationReason;
import com.bankati.switching.domain.Channel;
import com.bankati.switching.dto.AuthenticatedPayment;
import com.bankati.switching.dto.AuthorizationRequest;
import com.bankati.switching.dto.CancellationRequest;
import com.bankati.switching.dto.Merchant;
import com.bankati.switching.failure.FailureInjector;
import com.bankati.switching.failure.FailureSwitch;
import com.bankati.switching.service.TransactionJournal;
import com.sun.net.httpserver.HttpServer;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.core.functions.Either;
import io.github.resilience4j.retry.RetryRegistry;
import io.github.resilience4j.springboot3.circuitbreaker.autoconfigure.CircuitBreakerAutoConfiguration;
import io.github.resilience4j.springboot3.retry.autoconfigure.RetryAutoConfiguration;

@SpringBootTest(classes = IssuerResilienceTest.ConfigurationUnderTest.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
class IssuerResilienceTest {

    private static final String ISSUER = "BANQUE_C";
    private static final String BANK_URL = "http://bank.test";
    private static final String USER_URL = "http://user.test";

    @Autowired
    private IssuerProperties properties;
    @Autowired
    private CircuitBreakerRegistry breakers;
    @Autowired
    private RetryRegistry retries;

    @Test
    void issuerReadTimeoutLeavesAnUnknownResultAndDoesNotResendAuthorization() throws Exception {
        assertThat(properties.connectTimeout()).isEqualTo(Duration.ofSeconds(1));
        assertThat(properties.readTimeout()).isEqualTo(Duration.ofSeconds(5));

        var calls = new AtomicInteger();
        var release = new CountDownLatch(1);
        var bank = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        bank.createContext("/internal/authorizations", exchange -> {
            calls.incrementAndGet();
            try (exchange) {
                exchange.getRequestBody().readAllBytes();
                release.await(5, TimeUnit.SECONDS);
                exchange.sendResponseHeaders(204, -1);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        });
        bank.start();
        try {
            // Use the same HTTP client as production with a shorter wait for this test.
            var timeoutSettings = new IssuerProperties(
                    Map.of("SLOW_TEST", "http://127.0.0.1:" + bank.getAddress().getPort()),
                    properties.connectTimeout(), Duration.ofMillis(750));
            var client = issuer(new HttpClients(RestClient.builder()), timeoutSettings, tokens("test-token"));

            assertThat(client.authorize("SLOW_TEST", authorization())).isInstanceOf(Outcome.Unknown.class);
            assertThat(calls).hasValue(1);
            assertThat(breakers.circuitBreaker("SLOW_TEST").getMetrics().getNumberOfFailedCalls()).isEqualTo(1);
        } finally {
            release.countDown();
            bank.stop(0);
        }
    }

    @Test
    void breakerUsesConfiguredThresholdAndAllowsReversalsWhileOpen() {
        var settings = new IssuerProperties(Map.of(ISSUER, BANK_URL), properties.connectTimeout(), properties.readTimeout());
        var builder = RestClient.builder().baseUrl(BANK_URL);
        var bank = MockRestServiceServer.bindTo(builder).build();
        var http = mock(HttpClients.class);
        when(http.create(BANK_URL, settings.connectTimeout(), settings.readTimeout())).thenReturn(builder.build());
        var tokenProvider = tokens("test-token");
        var client = issuer(http, settings, tokenProvider);
        var breaker = breakers.circuitBreaker(ISSUER);
        var config = breaker.getCircuitBreakerConfig();
        assertThat(config.getSlidingWindowSize()).isEqualTo(10);
        assertThat(config.getMinimumNumberOfCalls()).isEqualTo(10);
        assertThat(config.getFailureRateThreshold()).isEqualTo(50);
        assertThat(config.getWaitIntervalFunctionInOpenState().apply(1)).isEqualTo(30_000);
        assertThat(config.isAutomaticTransitionFromOpenToHalfOpenEnabled()).isTrue();
        assertThat(config.getPermittedNumberOfCallsInHalfOpenState()).isEqualTo(3);

        var request = authorization();
        var id = request.transactionId();
        bank.expect(ExpectedCount.times(4), requestTo(BANK_URL + "/internal/authorizations")).andRespond(withServerError());
        bank.expect(requestTo(BANK_URL + "/internal/authorizations")).andRespond(withSuccess());
        bank.expect(ExpectedCount.times(5), requestTo(BANK_URL + "/internal/authorizations")).andRespond(withBadRequest());
        bank.expect(requestTo(BANK_URL + "/internal/cancellations"))
                .andRespond(withSuccess("""
                        {"transactionId":"%s","status":"ANNULEE","transactionKnown":true}
                        """.formatted(id), MediaType.APPLICATION_JSON));
        bank.expect(ExpectedCount.times(3), requestTo(BANK_URL + "/internal/authorizations"))
                .andRespond(withSuccess("""
                        {"transactionId":"%s","status":"AUTORISEE","authorizationCode":"ABC123",
                         "decidedAt":"2026-12-22T14:01:00Z"}
                        """.formatted(id), MediaType.APPLICATION_JSON));

        for (int attempt = 0; attempt < 5; attempt++) {
            assertThat(client.authorize(ISSUER, request)).isInstanceOf(Outcome.Unknown.class);
        }
        for (int attempt = 0; attempt < 4; attempt++) {
            assertThat(client.authorize(ISSUER, request)).isInstanceOf(Outcome.NotSent.class);
        }
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
        assertThat(client.authorize(ISSUER, request)).isInstanceOf(Outcome.NotSent.class);
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);

        assertThat(client.authorize(ISSUER, request)).isEqualTo(
                new Outcome.NotSent<>("disjoncteur ouvert, la banque n'est pas appelée"));
        verify(tokenProvider, times(10)).get("issuer-service");

        assertThat(client.cancel(ISSUER, new CancellationRequest(id, CancellationReason.TIMEOUT, Instant.now())))
                .isInstanceOf(Outcome.Answered.class);
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);

        breaker.transitionToHalfOpenState();
        for (int attempt = 0; attempt < 3; attempt++) {
            assertThat(client.authorize(ISSUER, request)).isInstanceOf(Outcome.Answered.class);
        }
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
        bank.verify();
    }

    @Test
    void unavailableTokenDoesNotConsumeTheBanksHalfOpenTrials() {
        String issuerCode = "TOKEN_FAILURE_TEST";
        var settings = new IssuerProperties(Map.of(issuerCode, BANK_URL),
                properties.connectTimeout(), properties.readTimeout());
        var builder = RestClient.builder().baseUrl(BANK_URL);
        var bank = MockRestServiceServer.bindTo(builder).build();
        var http = mock(HttpClients.class);
        when(http.create(BANK_URL, settings.connectTimeout(), settings.readTimeout())).thenReturn(builder.build());
        var tokens = mock(ServiceTokenProvider.class);
        when(tokens.get("issuer-service")).thenThrow(new ResourceAccessException("user-service unavailable"));
        var client = issuer(http, settings, tokens);
        var breaker = breakers.circuitBreaker(issuerCode);
        breaker.transitionToOpenState();
        breaker.transitionToHalfOpenState();

        for (int attempt = 0; attempt < 4; attempt++) {
            assertThat(client.authorize(issuerCode, authorization()))
                    .isEqualTo(new Outcome.NotSent<>("jeton de service indisponible"));
        }
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.HALF_OPEN);
        assertThat(breaker.getMetrics().getNumberOfBufferedCalls()).isZero();
        bank.verify();
    }

    @Test
    void retriesTokenTransportFailureOnceAndCachesTheResult() {
        var builder = RestClient.builder().baseUrl(USER_URL);
        var server = MockRestServiceServer.bindTo(builder).build();
        var provider = tokenProvider(builder);
        var timeout = new SocketTimeoutException("test timeout");
        var config = retries.retry("service-token").getRetryConfig();
        assertThat(config.getMaxAttempts()).isEqualTo(2);
        assertThat(config.getIntervalBiFunction().apply(1, Either.left(new ResourceAccessException("test", timeout))))
                .isEqualTo(200);

        server.expect(requestTo(USER_URL + "/api/auth/service-token")).andRespond(withException(timeout));
        server.expect(requestTo(USER_URL + "/api/auth/service-token"))
                .andRespond(withSuccess("""
                        {"accessToken":"test-token","tokenType":"Bearer","expiresIn":300}
                        """, MediaType.APPLICATION_JSON));

        assertThat(provider.get("issuer-service")).isEqualTo("test-token");
        assertThat(provider.get("issuer-service")).isEqualTo("test-token");
        server.verify();
    }

    @Test
    void doesNotRetryTokenRequestsRejectedByUserService() {
        var builder = RestClient.builder().baseUrl(USER_URL);
        var server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(USER_URL + "/api/auth/service-token")).andRespond(withBadRequest());

        assertThatThrownBy(() -> tokenProvider(builder).get("issuer-service"))
                .isInstanceOf(HttpClientErrorException.BadRequest.class);
        server.verify();
    }

    private IssuerClient issuer(HttpClients http, IssuerProperties settings, ServiceTokenProvider tokenProvider) {
        return new IssuerClient(http, settings, tokenProvider, breakers,
                new FailureInjector(new FailureSwitch(), mock(TransactionJournal.class), settings));
    }

    private ServiceTokenProvider tokenProvider(RestClient.Builder builder) {
        var http = mock(HttpClients.class);
        when(http.create(USER_URL, Duration.ofSeconds(1), Duration.ofSeconds(2))).thenReturn(builder.build());
        return new ServiceTokenProvider(http, USER_URL, "switch-service", "test-secret", retries);
    }

    private static ServiceTokenProvider tokens(String token) {
        var provider = mock(ServiceTokenProvider.class);
        when(provider.get("issuer-service")).thenReturn(token);
        return provider;
    }

    private static AuthorizationRequest authorization() {
        return new AuthorizationRequest(UUID.randomUUID(), 19990L, "MAD", Channel.EN_LIGNE,
                new Merchant(UUID.randomUUID(), "Boutique test", "MA"), new AuthenticatedPayment(UUID.randomUUID()),
                Instant.parse("2026-12-22T14:00:00Z"));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(IssuerProperties.class)
    @ImportAutoConfiguration({CircuitBreakerAutoConfiguration.class, RetryAutoConfiguration.class})
    static class ConfigurationUnderTest {
    }
}

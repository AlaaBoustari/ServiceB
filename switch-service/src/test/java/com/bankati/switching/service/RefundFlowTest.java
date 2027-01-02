package com.bankati.switching.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.SocketTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseActions;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestClient;

import com.bankati.switching.clearing.ClearingCalendar;
import com.bankati.switching.clearing.ClearingCalendarRepository;
import com.bankati.switching.client.HttpClients;
import com.bankati.switching.client.IssuerClient;
import com.bankati.switching.client.IssuerProperties;
import com.bankati.switching.client.ServiceTokenProvider;
import com.bankati.switching.client.TokenizationClient;
import com.bankati.switching.config.CorrelationIdFilter;
import com.bankati.switching.domain.BinRoute;
import com.bankati.switching.domain.Channel;
import com.bankati.switching.domain.Money;
import com.bankati.switching.domain.SettlementOperation;
import com.bankati.switching.domain.SwitchTransaction;
import com.bankati.switching.exception.GlobalExceptionHandler;
import com.bankati.switching.failure.FailureInjector;
import com.bankati.switching.failure.FailureSwitch;
import com.bankati.switching.repository.BinRouteRepository;
import com.bankati.switching.repository.ReversalRepository;
import com.bankati.switching.repository.SettlementOperationRepository;
import com.bankati.switching.repository.SwitchTransactionRepository;
import com.bankati.switching.repository.TransactionEventRepository;
import com.bankati.switching.web.SwitchController;
import com.fasterxml.jackson.databind.SerializationFeature;

import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;

class RefundFlowTest {

    private static final String REFUNDS = "/internal/refunds";
    private static final String ORIGINAL = "http://original-issuer.test";
    private static final String OTHER = "http://other-issuer.test";
    private static final LocalDate CLEARING_DATE = LocalDate.of(2027, 1, 3);
    private static final long CAPTURED = 19990;
    private final UUID transactionId = UUID.randomUUID();
    private final Map<UUID, SettlementOperation> recorded = new HashMap<>();
    private MockMvc api;
    private SettlementService settlements;
    private MockRestServiceServer originalIssuer;
    private MockRestServiceServer otherIssuer;

    @BeforeEach
    void setUp() {
        var transaction = new SwitchTransaction(transactionId, "original-request", Money.fromCents(CAPTURED),
                "MAD", Channel.TERMINAL, UUID.randomUUID(), "Boutique test", "MA", false);
        transaction.cardKnown("9999011234560011", "fingerprint");
        transaction.authorize("ABC123", Instant.now());
        transaction.capture();
        var transactions = mock(SwitchTransactionRepository.class);
        when(transactions.findByIdForUpdate(transactionId)).thenReturn(Optional.of(transaction));
        when(transactions.findById(transactionId)).thenReturn(Optional.of(transaction));
        var operations = mock(SettlementOperationRepository.class);
        when(operations.save(any(SettlementOperation.class))).thenAnswer(call -> {
            SettlementOperation operation = call.getArgument(0);
            assertThat(recorded.putIfAbsent(operation.getId(), operation)).isNull();
            return operation;
        });
        when(operations.findById(any(UUID.class)))
                .thenAnswer(call -> Optional.ofNullable(recorded.get(call.getArgument(0))));
        when(operations.findByIdForUpdate(any(UUID.class)))
                .thenAnswer(call -> Optional.ofNullable(recorded.get(call.getArgument(0))));
        when(operations.findByTransactionIdOrderByCreatedAt(transactionId))
                .thenAnswer(call -> recorded.values().stream().toList());
        when(operations.findDue(any(Instant.class), any())).thenAnswer(call -> {
            Instant now = call.getArgument(0);
            return recorded.values().stream().filter(operation -> operation.isDue(now))
                    .map(SettlementOperation::getId).toList();
        });

        var calendar = mock(ClearingCalendarRepository.class);
        var day = mock(ClearingCalendar.class);
        when(day.getOpenDate()).thenReturn(CLEARING_DATE);
        when(calendar.findForShare()).thenReturn(day);
        var reversals = mock(ReversalRepository.class);
        var journal = new TransactionJournal(transactions, mock(TransactionEventRepository.class), reversals);
        var store = new SettlementStore(transactions, operations, reversals, calendar, journal);
        var routes = mock(BinRouteRepository.class);
        var bin = mock(BinRoute.class);
        when(bin.getIssuerCode()).thenReturn("ORIGINAL");
        when(routes.findById("999901")).thenReturn(Optional.of(bin));

        var mapper = Jackson2ObjectMapperBuilder.json().featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .build();
        var converter = new MappingJackson2HttpMessageConverter(mapper);
        var original = clientBuilder(ORIGINAL, converter);
        var other = clientBuilder(OTHER, converter);
        originalIssuer = MockRestServiceServer.bindTo(original).build();
        otherIssuer = MockRestServiceServer.bindTo(other).build();
        var http = mock(HttpClients.class);
        var timeout = Duration.ofSeconds(1);
        when(http.create(ORIGINAL, timeout, timeout)).thenReturn(original.build());
        when(http.create(OTHER, timeout, timeout)).thenReturn(other.build());
        var tokens = mock(ServiceTokenProvider.class);
        when(tokens.get("issuer-service")).thenReturn("stub-service-token");
        var settings = new IssuerProperties(Map.of("ORIGINAL", ORIGINAL, "OTHER", OTHER), timeout, timeout);
        var issuer = new IssuerClient(http, settings, tokens, CircuitBreakerRegistry.ofDefaults(),
                new FailureInjector(new FailureSwitch(), journal, settings));
        var relay = new PaymentRelay(journal, mock(FraudRules.class), routes, issuer,
                mock(CardFingerprint.class), mock(TokenizationClient.class));
        settlements = new SettlementService(store, journal, relay, issuer);
        api = MockMvcBuilders.standaloneSetup(new SwitchController(relay, mock(ReversalService.class), settlements, store,
                        io.micrometer.observation.ObservationRegistry.NOOP))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(converter)
                .addFilters(new CorrelationIdFilter())
                .build();
    }

    @Test
    void partialRefundAndRemainingBalanceGoToOriginalIssuerInCents() throws Exception {
        UUID partial = UUID.randomUUID();
        UUID remainder = UUID.randomUUID();
        expectRefund(partial, 4900).andRespond(confirmed(partial, "CAPTUREE", 4900));
        expectRefund(remainder, 15090).andRespond(confirmed(remainder, "REMBOURSEE", CAPTURED));

        refund(partial, 4900).andExpect(status().isOk())
                .andExpect(jsonPath("$.transactionStatus").value("CAPTUREE"))
                .andExpect(jsonPath("$.refundedTotal").value(4900));
        refund(remainder, 15090).andExpect(status().isOk())
                .andExpect(jsonPath("$.refundId").value(remainder.toString()))
                .andExpect(jsonPath("$.transactionId").value(transactionId.toString()))
                .andExpect(jsonPath("$.transactionStatus").value("REMBOURSEE"))
                .andExpect(jsonPath("$.refundedTotal").value((int) CAPTURED));

        originalIssuer.verify();
        otherIssuer.verify();
        assertThat(recorded).hasSize(2);
    }

    @Test
    void fullRefundRetryAfterLostReplyReusesTheExactRequestAndCreditsOnce() throws Exception {
        UUID refundId = UUID.randomUUID();
        var credited = new HashMap<UUID, Long>();
        var firstBody = new AtomicReference<String>();
        expectRefund(refundId, CAPTURED).andRespond(request -> {
            firstBody.set(((MockClientHttpRequest) request).getBodyAsString());
            credited.put(refundId, CAPTURED);
            throw new SocketTimeoutException("réponse perdue après le crédit");
        });
        expectRefund(refundId, CAPTURED).andRespond(request -> {
            assertThat(((MockClientHttpRequest) request).getBodyAsString()).isEqualTo(firstBody.get());
            assertThat(credited.putIfAbsent(refundId, CAPTURED)).isEqualTo(CAPTURED);
            return confirmed(refundId, "REMBOURSEE", CAPTURED).createResponse(request);
        });

        refund(refundId, CAPTURED).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("EN_ATTENTE"));
        ReflectionTestUtils.setField(recorded.get(refundId), "nextAttemptAt", Instant.EPOCH);
        settlements.sendDue();
        refund(refundId, CAPTURED).andExpect(status().isOk())
                .andExpect(jsonPath("$.refundedTotal").value((int) CAPTURED));
        refund(refundId, CAPTURED).andExpect(status().isOk())
                .andExpect(jsonPath("$.refundId").value(refundId.toString()));
        refund(refundId, CAPTURED - 1).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_CONFLICT"));

        originalIssuer.verify();
        otherIssuer.verify();
        assertThat(recorded).hasSize(1);
        assertThat(credited).containsExactlyEntriesOf(Map.of(refundId, CAPTURED));
    }

    @Test
    void mismatchedIssuerConfirmationLeavesRefundPending() throws Exception {
        UUID refundId = UUID.randomUUID();
        expectRefund(refundId, CAPTURED).andRespond(confirmed(UUID.randomUUID(), "REMBOURSEE", CAPTURED));

        refund(refundId, CAPTURED).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("EN_ATTENTE"));
        assertThat(recorded.get(refundId).isPending()).isTrue();

        originalIssuer.verify();
        otherIssuer.verify();
    }

    private ResultActions refund(UUID refundId, long amount) throws Exception {
        return api.perform(post(REFUNDS).contentType(MediaType.APPLICATION_JSON).content("""
                {"refundId":"%s","transactionId":"%s","amount":%d,"currency":"MAD",
                 "requestedAt":"2027-01-03T12:00:00Z"}
                """.formatted(refundId, transactionId, amount)));
    }

    private ResponseActions expectRefund(UUID id, long amount) {
        return originalIssuer.expect(requestTo(ORIGINAL + REFUNDS))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer stub-service-token"))
                .andExpect(content().json("""
                        {"refundId":"%s","transactionId":"%s","amount":%d,"currency":"MAD","clearingDate":"%s"}
                        """.formatted(id, transactionId, amount, CLEARING_DATE)));
    }

    private ResponseCreator confirmed(UUID id, String status, long total) {
        return withSuccess("""
                {"refundId":"%s","transactionId":"%s","transactionStatus":"%s","refundedTotal":%d,"clearingDate":"%s"}
                """.formatted(id, transactionId, status, total, CLEARING_DATE), MediaType.APPLICATION_JSON);
    }

    private static RestClient.Builder clientBuilder(String url, MappingJackson2HttpMessageConverter converter) {
        return RestClient.builder().baseUrl(url).messageConverters(converters -> {
            converters.removeIf(MappingJackson2HttpMessageConverter.class::isInstance);
            converters.add(converter);
        });
    }
}

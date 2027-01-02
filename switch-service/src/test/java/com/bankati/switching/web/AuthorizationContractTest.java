package com.bankati.switching.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseActions;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestClient;

import com.bankati.switching.client.HttpClients;
import com.bankati.switching.client.IssuerClient;
import com.bankati.switching.client.IssuerProperties;
import com.bankati.switching.client.ServiceTokenProvider;
import com.bankati.switching.client.TokenizationClient;
import com.bankati.switching.config.CorrelationIdFilter;
import com.bankati.switching.domain.BinRoute;
import com.bankati.switching.domain.SwitchTransaction;
import com.bankati.switching.exception.GlobalExceptionHandler;
import com.bankati.switching.failure.FailureInjector;
import com.bankati.switching.failure.FailureSwitch;
import com.bankati.switching.repository.BinRouteRepository;
import com.bankati.switching.repository.ReversalRepository;
import com.bankati.switching.repository.SwitchTransactionRepository;
import com.bankati.switching.repository.TransactionEventRepository;
import com.bankati.switching.service.CardFingerprint;
import com.bankati.switching.service.FraudRules;
import com.bankati.switching.service.PaymentRelay;
import com.bankati.switching.service.ReversalService;
import com.bankati.switching.service.SettlementService;
import com.bankati.switching.service.SettlementStore;
import com.bankati.switching.service.TransactionJournal;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.swagger.v3.core.util.Yaml;

class AuthorizationContractTest {
    private final io.micrometer.observation.ObservationRegistry observations =
            io.micrometer.observation.ObservationRegistry.create();
    private static final String AUTHORIZATIONS = "/internal/authorizations";
    private static final String ISSUER_URL = "http://issuer.test";
    private static final UUID TRANSACTION_ID = UUID.fromString("7f3a1c52-2f0e-4b6d-9f57-0c1f5a4e8d21");
    private static final String REQUEST = """
            {
              "transactionId": "%s",
              "amount": 19990,
              "currency": "MAD",
              "channel": "TERMINAL",
              "merchant": {"merchantId": "d160e73b-d8a4-4caa-908c-db52cd265050", "name": "Boutique test", "country": "MA"},
              "payment": {"type": "CARTE", "pan": "9999011234560011", "expiry": "2030-05", "cvv": "123"},
              "requestedAt": "2026-12-22T14:00:00Z"
            }
            """.formatted(TRANSACTION_ID);

    private final ObjectMapper json = Jackson2ObjectMapperBuilder.json()
            .serializationInclusion(JsonInclude.Include.NON_NULL)
            .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS,
                    MapperFeature.ALLOW_COERCION_OF_SCALARS, DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .featuresToEnable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();
    private MockRestServiceServer issuer;
    private MockMvc switchApi;

    @BeforeEach
    void setUp() {
        observations.observationConfig().observationHandler(
                new io.micrometer.observation.ObservationHandler<io.micrometer.observation.Observation.Context>() {
                    @Override
                    public boolean supportsContext(io.micrometer.observation.Observation.Context context) {
                        return true;
                    }
                });
        var converter = new MappingJackson2HttpMessageConverter(json);
        var builder = RestClient.builder().baseUrl(ISSUER_URL).messageConverters(converters -> {
            converters.removeIf(MappingJackson2HttpMessageConverter.class::isInstance);
            converters.add(converter);
        });
        issuer = MockRestServiceServer.bindTo(builder).build();
        var timeout = Duration.ofSeconds(2);
        var settings = new IssuerProperties(Map.of("issuer-demo", ISSUER_URL), timeout, timeout);
        var httpClients = mock(HttpClients.class);
        when(httpClients.create(ISSUER_URL, timeout, timeout)).thenReturn(builder.build());
        var tokens = mock(ServiceTokenProvider.class);
        when(tokens.get("issuer-service")).thenReturn("test-service-token");

        var transactions = mock(SwitchTransactionRepository.class);
        var journal = new TransactionJournal(transactions, mock(TransactionEventRepository.class),
                mock(ReversalRepository.class));
        when(transactions.save(any(SwitchTransaction.class))).thenAnswer(call -> {
            SwitchTransaction transaction = call.getArgument(0);
            when(transactions.findByIdForUpdate(transaction.getId())).thenReturn(Optional.of(transaction));
            return transaction;
        });
        var failureInjector = new FailureInjector(new FailureSwitch(), journal, settings);
        var issuerClient = new IssuerClient(httpClients, settings, tokens, CircuitBreakerRegistry.ofDefaults(),
                failureInjector);
        var routes = mock(BinRouteRepository.class);
        var route = mock(BinRoute.class);
        when(route.getIssuerCode()).thenReturn("issuer-demo");
        when(routes.existsById("999901")).thenReturn(true);
        when(routes.findById("999901")).thenReturn(Optional.of(route));

        var relay = new PaymentRelay(journal, mock(FraudRules.class), routes, issuerClient,
                mock(CardFingerprint.class), mock(TokenizationClient.class));
        switchApi = MockMvcBuilders.standaloneSetup(new SwitchController(relay, mock(ReversalService.class),
                        mock(SettlementService.class), mock(SettlementStore.class),
                        observations))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(converter)
                .addFilters(new CorrelationIdFilter())
                .build();
    }

    @ParameterizedTest
    @CsvSource({"AUTORISEE,authorizationCode,ABC123", "REFUSEE,refusalCode,SOLDE_INSUFFISANT"})
    void relaysTheIssuerDecisionAndTransactionIdUnchanged(String decision, String decisionField, String value)
            throws Exception {
        String answer = """
                {"transactionId":"%s","status":"%s","%s":"%s","maskedPan":"999901******0011",
                 "decidedAt":"2026-12-22T14:01:00Z"}
                """.formatted(TRANSACTION_ID, decision, decisionField, value);
        expectIssuerRequest().andRespond(withSuccess(answer, MediaType.APPLICATION_JSON));

        var response = switchApi.perform(post(AUTHORIZATIONS).contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isOk()).andReturn().getResponse();
        JsonNode body = json.readTree(response.getContentAsString());
        assertThat(body).isEqualTo(json.readTree(answer));
        assertRequiredProperties("switch-api.yaml", "200", body);
        assertRequiredProperties("issuer-api.yaml", "200", body);
        issuer.verify();
    }

    @Test
    void keepsAnUnknownIssuerResultPending() throws Exception {
        expectIssuerRequest().andRespond(withServerError());
        var request = io.micrometer.observation.Observation.start("http.server.requests", observations);
        JsonNode body;
        try (var scope = request.openScope()) {
            var response = switchApi.perform(post(AUTHORIZATIONS).contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                    .andExpect(status().isAccepted()).andReturn().getResponse();
            body = json.readTree(response.getContentAsString());
            assertThat(request.getContext().getHighCardinalityKeyValue("cartati.transaction_id").getValue())
                    .isEqualTo(TRANSACTION_ID.toString());
        } finally {
            request.stop();
        }
        assertThat(body).isEqualTo(json.readTree(
                """
                {"transactionId":"%s","status":"EN_ATTENTE"}
                """.formatted(TRANSACTION_ID)));
        assertRequiredProperties("switch-api.yaml", "202", body);
        issuer.verify();
    }

    @Test
    void rejectsFractionalAmountsBeforeCallingTheIssuer() throws Exception {
        switchApi.perform(post(AUTHORIZATIONS).contentType(MediaType.APPLICATION_JSON)
                        .content(REQUEST.replace("19990", "199.90")))
                .andExpect(status().isBadRequest());
        issuer.verify();
    }

    private ResponseActions expectIssuerRequest() throws Exception {
        for (String contract : new String[]{"switch-api.yaml", "issuer-api.yaml"}) {
            JsonNode operation = authorizationOperation(contract);
            JsonNode schema = operation.path("requestBody").path("content").path("application/json").path("schema");
            assertRequiredFields(resolve(contract, schema), json.readTree(REQUEST));
        }
        return issuer.expect(requestTo(ISSUER_URL + AUTHORIZATIONS))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer test-service-token"))
                .andExpect(content().json(REQUEST, true));
    }

    private static void assertRequiredProperties(String contract, String status, JsonNode body) throws Exception {
        JsonNode schema = authorizationOperation(contract).path("responses").path(status)
                .path("content").path("application/json").path("schema");
        assertRequiredFields(resolve(contract, schema), body);
    }

    private static void assertRequiredFields(JsonNode schema, JsonNode body) {
        assertThat(schema.path("required").isEmpty()).isFalse();
        schema.path("required").forEach(field ->
                assertThat(body.hasNonNull(field.asText())).as("champ requis %s", field.asText()).isTrue());
    }

    private static JsonNode authorizationOperation(String contract) throws Exception {
        return readContract(contract).path("paths").path(AUTHORIZATIONS).path("post");
    }

    private static JsonNode resolve(String contract, JsonNode schema) throws Exception {
        if (!schema.has("$ref")) {
            return schema;
        }
        String[] reference = schema.path("$ref").asText().split("#", 2);
        return readContract(reference[0].isEmpty() ? contract : reference[0]).at(reference[1]);
    }

    private static JsonNode readContract(String name) throws Exception {
        return Yaml.mapper().readTree(Path.of("..", "contracts", name).toFile());
    }
}

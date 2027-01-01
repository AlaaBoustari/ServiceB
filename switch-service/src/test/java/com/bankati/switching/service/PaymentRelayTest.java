package com.bankati.switching.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.YearMonth;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.bankati.switching.client.IssuerClient;
import com.bankati.switching.client.Outcome;
import com.bankati.switching.client.TokenizationClient;
import com.bankati.switching.domain.BinRoute;
import com.bankati.switching.domain.Channel;
import com.bankati.switching.domain.Money;
import com.bankati.switching.domain.RefusalCode;
import com.bankati.switching.domain.SwitchTransaction;
import com.bankati.switching.dto.AuthorizationResponse;
import com.bankati.switching.dto.AuthorizationRequest;
import com.bankati.switching.dto.CardPayment;
import com.bankati.switching.dto.Merchant;
import com.bankati.switching.repository.BinRouteRepository;

class PaymentRelayTest {
    private final TransactionJournal journal = mock(TransactionJournal.class);
    private final FraudRules fraudRules = mock(FraudRules.class);
    private final BinRouteRepository routes = mock(BinRouteRepository.class);
    private final IssuerClient issuer = mock(IssuerClient.class);
    private final PaymentRelay relay = new PaymentRelay(journal, fraudRules, routes, issuer,
            mock(CardFingerprint.class), mock(TokenizationClient.class));

    @Test
    void sendsKnownBinToTheConfiguredIssuerWithTheOriginalRequest() {
        var request = request("9999011234560011");
        var route = mock(BinRoute.class);

        when(journal.register(any(SwitchTransaction.class))).thenAnswer(call -> call.getArgument(0));
        when(routes.existsById("999901")).thenReturn(true);
        when(routes.findById("999901")).thenReturn(Optional.of(route));
        when(route.getIssuerCode()).thenReturn("issuer-demo");
        when(journal.claimAuthorization(request.transactionId())).thenReturn(true);
        when(issuer.authorize("issuer-demo", request)).thenReturn(new Outcome.Unknown<>("délai dépassé"));
        var pending = mock(SwitchTransaction.class);
        when(pending.isPending()).thenReturn(true);
        when(journal.unknownResult(request.transactionId(), "délai dépassé")).thenReturn(pending);

        assertThat(relay.authorize(request)).isEmpty();
        verify(issuer).authorize("issuer-demo", request);
        verify(journal).unknownResult(request.transactionId(), "délai dépassé");
    }

    @Test
    void duplicateAfterDecisionReturnsTheOriginalAuthorizationWithoutResending() {
        var request = request("9999011234560011");
        var recorded = new SwitchTransaction(request.transactionId(), "request-hash",
                Money.fromCents(request.amount()), "MAD", Channel.TERMINAL,
                request.merchant().merchantId(), request.merchant().name(), "MA", false);
        recorded.authorize("ABC123", request.requestedAt());
        when(journal.register(any(SwitchTransaction.class))).thenReturn(recorded);

        assertThat(relay.authorize(request)).contains(AuthorizationResponse.of(recorded));
        assertThat(relay.authorize(request)).contains(AuthorizationResponse.of(recorded));
        verifyNoInteractions(issuer);
    }

    @Test
    void duplicateWhileAnotherRequestOwnsAuthorizationStaysPendingAndDoesNotResend() {
        var request = request("9999011234560011");
        var recorded = new SwitchTransaction(request.transactionId(), "request-hash",
                Money.fromCents(request.amount()), "MAD", Channel.TERMINAL,
                request.merchant().merchantId(), request.merchant().name(), "MA", false);
        recorded.authorizationSent();
        when(journal.register(any(SwitchTransaction.class))).thenReturn(recorded);
        when(journal.find(request.transactionId())).thenReturn(Optional.of(recorded));

        assertThat(relay.authorize(request)).isEmpty();
        verify(journal).claimAuthorization(request.transactionId());
        verifyNoInteractions(issuer);
    }

    @Test
    void exposesGenericFraudRefusalWithoutCallingTheIssuer() {
        var request = request("9999011234560011");
        when(journal.register(any(SwitchTransaction.class))).thenAnswer(call -> call.getArgument(0));
        when(routes.existsById("999901")).thenReturn(true);
        when(fraudRules.suspicion(any())).thenReturn(Optional.of("montant inhabituel"));
        var refused = new SwitchTransaction(request.transactionId(), "request-hash",
                Money.fromCents(request.amount()), "MAD", Channel.TERMINAL,
                request.merchant().merchantId(), request.merchant().name(), "MA", false);
        refused.refuse(RefusalCode.SUSPICION_FRAUDE, request.requestedAt());
        when(journal.refuse(request.transactionId(), RefusalCode.SUSPICION_FRAUDE, "montant inhabituel"))
                .thenReturn(refused);

        assertThat(relay.authorize(request).orElseThrow().refusalCode()).isEqualTo(RefusalCode.SUSPICION_FRAUDE);
        verifyNoInteractions(issuer);
    }

    @Test
    void unknownBinIsRefusedWithoutCallingAnIssuer() {
        var request = request("9999991234560011");
        when(journal.register(any(SwitchTransaction.class))).thenAnswer(call -> call.getArgument(0));
        when(journal.refuse(request.transactionId(), RefusalCode.CARTE_INVALIDE, "aucune banque pour le BIN 999999"))
                .thenAnswer(call -> {
                    var transaction = new SwitchTransaction(request.transactionId(), "request-hash",
                            Money.fromCents(request.amount()), "MAD", Channel.TERMINAL,
                            request.merchant().merchantId(), request.merchant().name(), "MA", false);
                    transaction.refuse(RefusalCode.CARTE_INVALIDE, request.requestedAt());
                    return transaction;
                });

        var answer = relay.authorize(request).orElseThrow();
        assertThat(answer.transactionId()).isEqualTo(request.transactionId());
        assertThat(answer.refusalCode()).isEqualTo(RefusalCode.CARTE_INVALIDE);
        verifyNoInteractions(issuer);
    }

    private static AuthorizationRequest request(String pan) {
        return new AuthorizationRequest(UUID.randomUUID(), 19990L, "MAD", Channel.TERMINAL,
                new Merchant(UUID.randomUUID(), "Boutique test", "MA"),
                new CardPayment(pan, YearMonth.of(2030, 5), "123"), Instant.parse("2026-12-22T14:00:00Z"));
    }
}

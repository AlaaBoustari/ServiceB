package com.bankati.switching.web;

import java.util.Optional;
import java.util.UUID;

import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.bankati.switching.domain.TransactionStatus;
import com.bankati.switching.dto.AuthenticationRequest;
import com.bankati.switching.dto.AuthenticationResponse;
import com.bankati.switching.dto.AuthorizationRequest;
import com.bankati.switching.dto.CancellationRequest;
import com.bankati.switching.dto.CancellationResponse;
import com.bankati.switching.dto.CaptureRequest;
import com.bankati.switching.dto.PendingResponse;
import com.bankati.switching.dto.RefundRequest;
import com.bankati.switching.dto.TransactionView;
import com.bankati.switching.service.PaymentRelay;
import com.bankati.switching.service.ReversalService;
import com.bankati.switching.service.SettlementService;
import com.bankati.switching.service.SettlementStore;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.micrometer.observation.ObservationRegistry;
import jakarta.validation.Valid;

/**
 * Appels de l'équipe A (contracts/switch-api.yaml). SecurityConfig n'accepte que acquirer-service.
 */
@RestController
@RequestMapping("/internal")
@Tag(name = "Acquéreur vers switch")
public class SwitchController {

    private final PaymentRelay relay;
    private final ReversalService reversals;
    private final SettlementService settlement;
    private final SettlementStore settlements;
    private final ObservationRegistry observations;

    public SwitchController(PaymentRelay relay, ReversalService reversals, SettlementService settlement,
                            SettlementStore settlements, ObservationRegistry observations) {
        this.relay = relay;
        this.reversals = reversals;
        this.settlement = settlement;
        this.settlements = settlements;
        this.observations = observations;
    }

    @PostMapping("/authentications")
    @Operation(summary = "Démarrer un paiement en ligne (étape OTP)")
    public AuthenticationResponse authenticate(@Valid @RequestBody AuthenticationRequest request) {
        trace(request.transactionId());
        return relay.authenticate(request);
    }

    @PostMapping("/authorizations")
    @Operation(summary = "Demander l'autorisation. 202 : résultat inconnu, A garde EN_ATTENTE")
    public ResponseEntity<?> authorize(@Valid @RequestBody AuthorizationRequest request) {
        trace(request.transactionId());
        return okOrPending(relay.authorize(request), request.transactionId());
    }

    @PostMapping("/captures")
    @Operation(summary = "Débiter un paiement autorisé. 202 : la banque n'a pas encore confirmé, B s'en occupe")
    public ResponseEntity<?> capture(@Valid @RequestBody CaptureRequest request) {
        trace(request.transactionId());
        return okOrPending(settlement.capture(request), request.transactionId());
    }

    @PostMapping("/refunds")
    @Operation(summary = "Rembourser un paiement capturé. 202 : la banque n'a pas encore confirmé, B s'en occupe")
    public ResponseEntity<?> refund(@Valid @RequestBody RefundRequest request) {
        trace(request.transactionId());
        return okOrPending(settlement.refund(request), request.transactionId());
    }

    @PostMapping("/cancellations")
    @Operation(summary = "Annuler avant capture. Un identifiant inconnu est mémorisé comme annulé")
    public CancellationResponse cancel(@Valid @RequestBody CancellationRequest request) {
        trace(request.transactionId());
        return reversals.cancel(request);
    }

    @GetMapping("/transactions/{transactionId}")
    @Operation(summary = "Dernier état connu d'une transaction")
    public TransactionView find(@PathVariable UUID transactionId) {
        trace(transactionId);
        return settlements.view(transactionId);
    }

    private static ResponseEntity<?> okOrPending(Optional<?> result, UUID transactionId) {
        return result.<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(HttpStatus.ACCEPTED)
                        .body(new PendingResponse(transactionId, TransactionStatus.EN_ATTENTE)));
    }

    /** Présent ensuite sur chaque ligne de log. CorrelationIdFilter vide le contexte à la fin. */
    private void trace(UUID transactionId) {
        String id = transactionId.toString();
        MDC.put("transactionId", id);
        var observation = observations.getCurrentObservation();
        if (observation != null) {
            observation.highCardinalityKeyValue("cartati.transaction_id", id);
        }
    }
}

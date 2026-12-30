package com.bankati.switching.web;

import java.time.Duration;
import java.util.List;
import java.util.stream.Collectors;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.bankati.switching.dto.FailureModeRequest;
import com.bankati.switching.dto.FailureModeView;
import com.bankati.switching.dto.FailureModeView.CircuitState;
import com.bankati.switching.dto.JournalEntry;
import com.bankati.switching.failure.FailureSwitch;
import com.bankati.switching.repository.ReversalRepository;
import com.bankati.switching.service.JournalReader;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/** Point d'administration « mode panne » demandé par le cahier des charges. */
@RestController
@RequestMapping("/api/switch")
@PreAuthorize("hasRole('ENSEIGNANT')")
@Tag(name = "Enseignant")
public class TeacherController {

    private static final int DEFAULT_MINUTES = 10;

    private final FailureSwitch failures;
    private final CircuitBreakerRegistry breakers;
    private final ReversalRepository reversals;
    private final JournalReader journal;

    public TeacherController(FailureSwitch failures, CircuitBreakerRegistry breakers, ReversalRepository reversals,
                             JournalReader journal) {
        this.failures = failures;
        this.breakers = breakers;
        this.reversals = reversals;
        this.journal = journal;
    }

    @GetMapping("/failure-mode")
    @Operation(summary = "Panne active, état des disjoncteurs et annulations en attente")
    public FailureModeView current() {
        FailureSwitch.State state = failures.current();
        return new FailureModeView(state.mode(), state.until(),
                breakers.getAllCircuitBreakers().stream()
                        .collect(Collectors.toMap(CircuitBreaker::getName, b -> stateOf(b.getState()))),
                reversals.countByConfirmedAtIsNull());
    }

    @PutMapping("/failure-mode")
    @Operation(summary = "Déclencher ou arrêter une panne")
    public FailureModeView change(@AuthenticationPrincipal Jwt teacher, @Valid @RequestBody FailureModeRequest request) {
        int minutes = request.minutes() == null ? DEFAULT_MINUTES : request.minutes();
        failures.change(request.mode(), Duration.ofMinutes(minutes), teacher.getSubject());
        return current();
    }

    @GetMapping("/transactions")
    @Operation(summary = "Journal : les 20 dernières transactions, étape par étape")
    public List<JournalEntry> transactions() {
        return journal.latest();
    }

    private static CircuitState stateOf(CircuitBreaker.State state) {
        return switch (state) {
            case OPEN, FORCED_OPEN -> CircuitState.OUVERT;
            case HALF_OPEN -> CircuitState.ESSAI;
            default -> CircuitState.FERME;
        };
    }
}

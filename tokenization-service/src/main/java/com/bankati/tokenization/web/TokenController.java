package com.bankati.tokenization.web;

import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.bankati.tokenization.dto.ResolutionRequest;
import com.bankati.tokenization.dto.ResolutionResponse;
import com.bankati.tokenization.dto.TokenRequest;
import com.bankati.tokenization.dto.TokenResponse;
import com.bankati.tokenization.service.TokenStore;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/** Appels de la banque et du switch (contracts/tokenization-api.yaml). SecurityConfig décide qui appelle quoi. */
@RestController
@RequestMapping("/internal/tokens")
@Tag(name = "Tokenisation")
public class TokenController {

    private final TokenStore store;

    public TokenController(TokenStore store) {
        this.store = store;
    }

    @PostMapping
    @Operation(summary = "Créer un jeton pour une carte (issuer-service)")
    public ResponseEntity<TokenResponse> create(@Valid @RequestBody TokenRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(store.create(request));
    }

    @DeleteMapping("/{token}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Supprimer un jeton (issuer-service). Peut être renvoyé sans danger")
    public void delete(@PathVariable String token) {
        store.delete(token);
    }

    @PostMapping("/resolutions")
    @Operation(summary = "Vérifier un cryptogramme et retrouver le numéro (switch-service)")
    public ResponseEntity<ResolutionResponse> resolve(@Valid @RequestBody ResolutionRequest request) {
        MDC.put("transactionId", request.transactionId().toString());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(resolveOnce(request));
    }

    private ResolutionResponse resolveOnce(ResolutionRequest request) {
        try {
            return store.resolve(request.transactionId(), request.payment());
        } catch (DataIntegrityViolationException ex) {
            // Une copie est passée au même instant. Elle est enregistrée maintenant : on la verra.
            return store.resolve(request.transactionId(), request.payment());
        }
    }
}

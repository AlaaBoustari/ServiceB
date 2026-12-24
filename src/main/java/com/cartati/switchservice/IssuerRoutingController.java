package com.cartati.switchservice;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class IssuerRoutingController {

    private static final String DEMO_BIN = "999999";

    @GetMapping("/internal/issuer-routes/{bin}")
    public IssuerRoute resolveIssuer(@PathVariable String bin) {
        if (!bin.matches("[0-9]{6}|[0-9]{8}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Format de BIN invalide");
        }
        if (!DEMO_BIN.equals(bin)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Émetteur introuvable");
        }
        return new IssuerRoute("cartati-emetteur-demo");
    }

    public record IssuerRoute(String issuer) {
    }
}

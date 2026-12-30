package com.bankati.tokenization.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param validity  durée de vie d'un QR code
 * @param clockSkew avance tolérée de l'horloge du téléphone
 */
@ConfigurationProperties("bankati.tokens")
public record TokenProperties(String vaultKey, Duration validity, Duration clockSkew) {

    @Override
    public String toString() {
        return "TokenProperties[validity=" + validity + "]";
    }
}

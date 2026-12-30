package com.bankati.tokenization.dto;

/** @param deviceKey clé du téléphone, 32 octets en base64. Renvoyée une seule fois. */
public record TokenResponse(String token, String deviceKey) {

    @Override
    public String toString() {
        return "TokenResponse[masqué]";
    }
}

package com.bankati.switching.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Empreinte secrète d'un numéro de carte. L'anti-fraude reconnaît ainsi une carte déjà vue
 * sans que B stocke son numéro. La clé est différente de celle de l'équipe C.
 */
@Component
public class CardFingerprint {

    private final SecretKeySpec key;

    public CardFingerprint(@Value("${bankati.keys.card-fingerprint}") String base64Key) {
        byte[] bytes = Base64.getDecoder().decode(base64Key);
        if (bytes.length != 32) {
            throw new IllegalStateException("CARD_FINGERPRINT_KEY doit contenir 32 octets en base64 (voir README)");
        }
        this.key = new SecretKeySpec(bytes, "HmacSHA256");
    }

    public String ofPan(String pan) {
        return hmac("pan:" + pan);
    }

    public String ofRequest(String content) {
        return hmac("demande:" + content);
    }

    private String hmac(String content) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            return HexFormat.of().formatHex(mac.doFinal(content.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("HMAC indisponible", ex);
        }
    }
}

package com.bankati.tokenization.crypto;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Component;

import com.bankati.tokenization.config.TokenProperties;
import com.bankati.tokenization.dto.WalletPayment;

/**
 * Cryptographie des jetons.
 * <ul>
 *   <li>Coffre : numéro de carte et clé du téléphone chiffrés en AES-GCM.</li>
 *   <li>Cryptogramme : HMAC-SHA256 calculé par le téléphone avec sa clé, recalculé et comparé ici.</li>
 * </ul>
 */
@Component
public class TokenCrypto {

    private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;

    private final SecureRandom random = new SecureRandom();
    private final SecretKeySpec vaultKey;

    public TokenCrypto(TokenProperties properties) {
        byte[] key = Base64.getDecoder().decode(properties.vaultKey());
        if (key.length != 32) {
            throw new IllegalStateException("TOKEN_VAULT_KEY doit contenir 32 octets en base64 (voir README)");
        }
        this.vaultKey = new SecretKeySpec(key, "AES");
    }

    /** Tiré au hasard : impossible de calculer le numéro de carte à partir du jeton, même avec toutes les clés. */
    public String newToken() {
        StringBuilder token = new StringBuilder("tok_");
        for (int i = 0; i < 24; i++) {
            token.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return token.toString();
    }

    public byte[] newDeviceKey() {
        byte[] key = new byte[32];
        random.nextBytes(key);
        return key;
    }

    /** Le jeton et l'usage sont liés au chiffré : on ne peut pas déplacer une valeur dans une autre ligne ou colonne. */
    public String encrypt(byte[] secret, String token, String usage) {
        byte[] iv = new byte[IV_LENGTH];
        random.nextBytes(iv);
        byte[] encrypted = aes(Cipher.ENCRYPT_MODE, iv, secret, token, usage);
        return Base64.getEncoder().encodeToString(
                ByteBuffer.allocate(iv.length + encrypted.length).put(iv).put(encrypted).array());
    }

    public byte[] decrypt(String stored, String token, String usage) {
        ByteBuffer buffer = ByteBuffer.wrap(Base64.getDecoder().decode(stored));
        byte[] iv = new byte[IV_LENGTH];
        buffer.get(iv);
        byte[] encrypted = new byte[buffer.remaining()];
        buffer.get(encrypted);
        return aes(Cipher.DECRYPT_MODE, iv, encrypted, token, usage);
    }

    /** Message signé par le téléphone : jeton|compteur|date en millisecondes. Voir contracts/tokenization-api.yaml. */
    public boolean isAuthentic(WalletPayment payment, byte[] deviceKey) {
        String message = "%s|%d|%d".formatted(payment.token(), payment.counter(), payment.generatedAt().toEpochMilli());
        byte[] expected = hmac(deviceKey, message);
        // Comparaison à durée constante : le temps de réponse ne révèle pas combien de caractères sont bons.
        return MessageDigest.isEqual(expected, HexFormat.of().parseHex(payment.cryptogram()));
    }

    /** Pour reconnaître la même demande renvoyée, sans garder le cryptogramme. */
    public static String requestHash(WalletPayment payment) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest("%s|%d|%s|%s".formatted(
                    payment.token(), payment.counter(), payment.generatedAt(), payment.cryptogram())
                    .getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("SHA-256 indisponible", ex);
        }
    }

    private byte[] aes(int mode, byte[] iv, byte[] input, String token, String usage) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, vaultKey, new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD((usage + ":" + token).getBytes(StandardCharsets.UTF_8));
            return cipher.doFinal(input);
        } catch (GeneralSecurityException ex) {
            // Ni le jeton ni le message d'origine ne sont repris : cette erreur finit dans les logs.
            throw new IllegalStateException("Chiffrement ou déchiffrement impossible dans le coffre");
        }
    }

    private static byte[] hmac(byte[] key, String content) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(content.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("HMAC indisponible", ex);
        }
    }
}

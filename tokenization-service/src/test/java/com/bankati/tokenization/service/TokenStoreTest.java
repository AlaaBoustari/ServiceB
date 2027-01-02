package com.bankati.tokenization.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.bankati.tokenization.config.TokenProperties;
import com.bankati.tokenization.crypto.TokenCrypto;
import com.bankati.tokenization.domain.CardToken;
import com.bankati.tokenization.domain.InvalidReason;
import com.bankati.tokenization.domain.Resolution;
import com.bankati.tokenization.dto.ResolutionResponse;
import com.bankati.tokenization.dto.TokenRequest;
import com.bankati.tokenization.dto.TokenResponse;
import com.bankati.tokenization.dto.WalletPayment;
import com.bankati.tokenization.repository.CardTokenRepository;
import com.bankati.tokenization.repository.ResolutionRepository;

class TokenStoreTest {

    private static final String PAN = "9999011234560011";
    private static final YearMonth EXPIRY = YearMonth.of(2030, 5);
    private static final long COUNTER = 1L;

    private final CardTokenRepository tokens = mock(CardTokenRepository.class);
    private final ResolutionRepository resolutions = mock(ResolutionRepository.class);
    private final TokenStore store = store();
    private TokenResponse wallet;

    @BeforeEach
    void enrolTestCard() {
        wallet = store.create(new TokenRequest(PAN, EXPIRY));
        var record = ArgumentCaptor.forClass(CardToken.class);
        verify(tokens).save(record.capture());
        when(tokens.findById(wallet.token())).thenReturn(Optional.of(record.getValue()));
    }

    @Test
    void validCryptogramResolvesTheOriginalCard() throws Exception {
        UUID id = UUID.randomUUID();
        WalletPayment payment = signedPayment();
        assertThat(store.resolve(id, payment)).isEqualTo(ResolutionResponse.valid(id, PAN, EXPIRY));

        var resolution = ArgumentCaptor.forClass(Resolution.class);
        verify(resolutions).saveAndFlush(resolution.capture());
        assertThat(resolution.getValue().getReason()).isNull();
    }

    @Test
    void invalidCryptogramDoesNotExposeCardOrConsumeTheCounter() throws Exception {
        var consumed = modelUsedCounter();
        UUID invalidId = UUID.randomUUID();
        WalletPayment valid = signedPayment();
        String signature = valid.cryptogram();
        String invalidSignature = (signature.startsWith("0") ? "1" : "0") + signature.substring(1);
        var invalid = new WalletPayment("JETON", wallet.token(), invalidSignature, COUNTER, valid.generatedAt());

        assertThat(store.resolve(invalidId, invalid)).isEqualTo(
                ResolutionResponse.invalid(invalidId, InvalidReason.CRYPTOGRAMME_INVALIDE));
        assertThat(consumed).isFalse();
        UUID validId = UUID.randomUUID();
        assertThat(store.resolve(validId, valid)).isEqualTo(ResolutionResponse.valid(validId, PAN, EXPIRY));
        assertThat(consumed).isTrue();
    }

    @Test
    void consumedCryptogramCannotResolveAnotherTransaction() throws Exception {
        modelUsedCounter();
        UUID original = UUID.randomUUID();
        UUID different = UUID.randomUUID();
        WalletPayment payment = signedPayment();

        assertThat(store.resolve(original, payment)).isEqualTo(ResolutionResponse.valid(original, PAN, EXPIRY));
        assertThat(store.resolve(different, payment)).isEqualTo(
                ResolutionResponse.invalid(different, InvalidReason.CRYPTOGRAMME_REJOUE));

        var records = ArgumentCaptor.forClass(Resolution.class);
        verify(resolutions, times(2)).saveAndFlush(records.capture());
        assertThat(records.getAllValues()).extracting(Resolution::getReason)
                .containsExactly(null, InvalidReason.CRYPTOGRAMME_REJOUE);
    }

    @Test
    void retryOfTheSameTransactionReturnsTheRecordedResolution() throws Exception {
        modelUsedCounter();
        UUID id = UUID.randomUUID();
        WalletPayment payment = signedPayment();
        ResolutionResponse answer = store.resolve(id, payment);
        var record = ArgumentCaptor.forClass(Resolution.class);
        verify(resolutions).saveAndFlush(record.capture());
        when(resolutions.findById(id)).thenReturn(Optional.of(record.getValue()));

        assertThat(store.resolve(id, payment)).isEqualTo(answer);
        verify(resolutions).saveAndFlush(any(Resolution.class));
    }

    private AtomicBoolean modelUsedCounter() {
        var used = new AtomicBoolean();
        when(resolutions.existsByTokenAndCounterAndReasonIsNull(wallet.token(), COUNTER))
                .thenAnswer(call -> used.get());
        when(resolutions.saveAndFlush(any(Resolution.class))).thenAnswer(call -> {
            Resolution saved = call.getArgument(0);
            if (saved.getReason() == null) {
                used.set(true);
            }
            return saved;
        });
        return used;
    }

    private WalletPayment signedPayment() throws GeneralSecurityException {
        Instant now = Instant.now();
        var mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(Base64.getDecoder().decode(wallet.deviceKey()), "HmacSHA256"));
        String message = "%s|%d|%d".formatted(wallet.token(), COUNTER, now.toEpochMilli());
        String cryptogram = HexFormat.of().formatHex(mac.doFinal(message.getBytes(StandardCharsets.UTF_8)));
        return new WalletPayment("JETON", wallet.token(), cryptogram, COUNTER, now);
    }

    private TokenStore store() {
        String testKey = Base64.getEncoder().encodeToString(new byte[32]);
        var properties = new TokenProperties(testKey, Duration.ofSeconds(60), Duration.ofSeconds(5));
        return new TokenStore(tokens, resolutions, new TokenCrypto(properties), properties);
    }
}

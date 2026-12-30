package com.bankati.switching.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.bankati.switching.exception.BusinessException;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Transaction vue par le switch. Son identifiant est celui créé par l'équipe A.
 */
@Entity
@Table(name = "transactions")
public class SwitchTransaction {

    @Id
    private UUID id;

    @Column(name = "request_hash", length = 64)
    private String requestHash;

    @Column(precision = 15, scale = 2)
    private BigDecimal amount;

    @Column(length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Channel channel;

    @Column(name = "merchant_id")
    private UUID merchantId;

    @Column(name = "merchant_name", length = 100)
    private String merchantName;

    @Column(name = "merchant_country", length = 2)
    private String merchantCountry;

    /** Paiement par QR code. La carte est inconnue tant que le jeton n'est pas converti. */
    @Column(nullable = false, updatable = false)
    private boolean wallet;

    @Column(length = 6)
    private String bin;

    @Column(name = "masked_pan", length = 16)
    private String maskedPan;

    @Column(name = "pan_fingerprint", length = 64)
    private String panFingerprint;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransactionStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "refusal_code", length = 30)
    private RefusalCode refusalCode;

    @Column(name = "authorization_code", length = 6)
    private String authorizationCode;

    @Column(name = "authentication_id")
    private UUID authenticationId;

    @Column(name = "authentication_expires_at")
    private Instant authenticationExpiresAt;

    /** Moment où la demande d'autorisation est partie vers C. Elle ne part qu'une seule fois. */
    @Column(name = "authorization_requested_at")
    private Instant authorizationRequestedAt;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private Long version;

    protected SwitchTransaction() {
        // requis par JPA
    }

    /** Demande reçue de A. La carte est ajoutée par cardKnown : tout de suite, ou après conversion du jeton. */
    public SwitchTransaction(UUID id, String requestHash, BigDecimal amount, String currency, Channel channel,
                             UUID merchantId, String merchantName, String merchantCountry, boolean wallet) {
        this.id = id;
        this.requestHash = requestHash;
        this.amount = amount;
        this.currency = currency;
        this.channel = channel;
        this.merchantId = merchantId;
        this.merchantName = merchantName;
        this.merchantCountry = merchantCountry;
        this.wallet = wallet;
        this.status = TransactionStatus.EN_ATTENTE;
        this.createdAt = Instant.now();
        this.updatedAt = createdAt;
    }

    /** Le numéro complet n'est pas gardé : seulement les 6 premiers et les 4 derniers chiffres, et une empreinte. */
    public void cardKnown(String pan, String panFingerprint) {
        this.bin = pan.substring(0, 6);
        this.maskedPan = bin + "******" + pan.substring(12);
        this.panFingerprint = panFingerprint;
    }

    /** Annulation d'une demande jamais reçue. On retient l'identifiant : la demande en retard sera ignorée. */
    public static SwitchTransaction cancelledBeforeRequest(UUID id) {
        SwitchTransaction t = new SwitchTransaction();
        t.id = id;
        t.createdAt = Instant.now();
        t.updatedAt = t.createdAt;
        t.decidedAt = t.createdAt;
        t.status = TransactionStatus.ANNULEE;
        return t;
    }

    public void otpSent(UUID authenticationId, Instant expiresAt) {
        this.authenticationId = authenticationId;
        this.authenticationExpiresAt = expiresAt;
        this.updatedAt = Instant.now();
    }

    public void authorizationSent() {
        this.authorizationRequestedAt = Instant.now();
        this.updatedAt = authorizationRequestedAt;
    }

    public void authorize(String authorizationCode, Instant decidedAt) {
        moveTo(TransactionStatus.AUTORISEE);
        this.authorizationCode = authorizationCode;
        this.decidedAt = decidedAt;
    }

    public void refuse(RefusalCode code, Instant decidedAt) {
        moveTo(TransactionStatus.REFUSEE);
        this.refusalCode = code;
        this.decidedAt = decidedAt;
    }

    public void cancel(Instant decidedAt) {
        moveTo(TransactionStatus.ANNULEE);
        this.decidedAt = decidedAt;
    }

    public void capture() {
        moveTo(TransactionStatus.CAPTUREE);
    }

    public void fullyRefunded() {
        moveTo(TransactionStatus.REMBOURSEE);
    }

    private void moveTo(TransactionStatus next) {
        if (!status.canBecome(next)) {
            throw BusinessException.conflict("INVALID_TRANSITION", "Passage de " + status + " à " + next + " interdit");
        }
        this.status = next;
        this.updatedAt = Instant.now();
    }

    public boolean isPending() {
        return status == TransactionStatus.EN_ATTENTE;
    }

    /** Refusée ou annulée : plus rien ne peut changer. */
    public boolean isFinal() {
        return status == TransactionStatus.REFUSEE || status == TransactionStatus.ANNULEE;
    }

    public boolean isCancelledBeforeRequest() {
        return requestHash == null;
    }

    /** Même paiement que celui de l'étape OTP ? Le montant ne doit pas changer entre les deux. */
    public boolean isSamePayment(BigDecimal amount, String currency, UUID merchantId, UUID authenticationId) {
        return this.amount.compareTo(amount) == 0 && this.currency.equals(currency)
                && this.merchantId.equals(merchantId) && authenticationId.equals(this.authenticationId);
    }

    public UUID getId() {
        return id;
    }

    public boolean isWallet() {
        return wallet;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public Channel getChannel() {
        return channel;
    }

    public String getMerchantName() {
        return merchantName;
    }

    public String getMerchantCountry() {
        return merchantCountry;
    }

    public String getBin() {
        return bin;
    }

    public String getMaskedPan() {
        return maskedPan;
    }

    public String getPanFingerprint() {
        return panFingerprint;
    }

    public TransactionStatus getStatus() {
        return status;
    }

    public RefusalCode getRefusalCode() {
        return refusalCode;
    }

    public String getAuthorizationCode() {
        return authorizationCode;
    }

    public UUID getAuthenticationId() {
        return authenticationId;
    }

    public Instant getAuthenticationExpiresAt() {
        return authenticationExpiresAt;
    }

    public Instant getAuthorizationRequestedAt() {
        return authorizationRequestedAt;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}

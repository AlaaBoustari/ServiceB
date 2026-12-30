package com.bankati.tokenization.domain;

import java.time.Instant;
import java.time.YearMonth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Jeton d'une carte ajoutée à un téléphone. Le numéro et la clé n'existent ici que chiffrés. */
@Entity
@Table(name = "card_tokens")
public class CardToken {

    @Id
    @Column(length = 28)
    private String token;

    @Column(name = "pan_encrypted", length = 200)
    private String panEncrypted;

    @Column(nullable = false, updatable = false, length = 7)
    private String expiry;

    @Column(name = "device_key_encrypted", length = 200)
    private String deviceKeyEncrypted;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    protected CardToken() {
        // requis par JPA
    }

    public CardToken(String token, String panEncrypted, YearMonth expiry, String deviceKeyEncrypted) {
        this.token = token;
        this.panEncrypted = panEncrypted;
        this.expiry = expiry.toString();
        this.deviceKeyEncrypted = deviceKeyEncrypted;
        this.createdAt = Instant.now();
    }

    /** Le numéro et la clé sont effacés. Le jeton reste, pour ne jamais être donné à une autre carte. */
    public void delete() {
        if (deletedAt == null) {
            this.deletedAt = Instant.now();
            this.panEncrypted = null;
            this.deviceKeyEncrypted = null;
        }
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public String getToken() {
        return token;
    }

    public String getPanEncrypted() {
        return panEncrypted;
    }

    public YearMonth getExpiry() {
        return YearMonth.parse(expiry);
    }

    public String getDeviceKeyEncrypted() {
        return deviceKeyEncrypted;
    }
}

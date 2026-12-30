package com.bankati.switching.clearing;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Fichier de compensation publié. Il ne change plus jamais. */
@Entity
@Table(name = "clearing_files")
public class ClearingFile {

    @Id
    private UUID id;

    @Column(name = "clearing_date", nullable = false, updatable = false)
    private LocalDate clearingDate;

    @Column(name = "issuer_code", nullable = false, updatable = false, length = 30)
    private String issuerCode;

    @Column(name = "line_count", nullable = false, updatable = false)
    private int lineCount;

    @Column(nullable = false, updatable = false, length = 64)
    private String sha256;

    @Column(nullable = false, updatable = false, columnDefinition = "text")
    private String content;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ClearingFile() {
        // requis par JPA
    }

    public ClearingFile(UUID id, LocalDate clearingDate, String issuerCode, int lineCount, String sha256,
                        String content, Instant createdAt) {
        this.id = id;
        this.clearingDate = clearingDate;
        this.issuerCode = issuerCode;
        this.lineCount = lineCount;
        this.sha256 = sha256;
        this.content = content;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public LocalDate getClearingDate() {
        return clearingDate;
    }

    public String getIssuerCode() {
        return issuerCode;
    }

    public int getLineCount() {
        return lineCount;
    }

    public String getSha256() {
        return sha256;
    }

    public String getContent() {
        return content;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

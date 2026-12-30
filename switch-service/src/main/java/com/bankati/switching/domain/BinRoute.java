package com.bankati.switching.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "bin_routes")
public class BinRoute {

    @Id
    @Column(length = 6)
    private String bin;

    @Column(name = "issuer_code", nullable = false, length = 30)
    private String issuerCode;

    @Column(nullable = false, length = 100)
    private String label;

    protected BinRoute() {
        // requis par JPA
    }

    public String getIssuerCode() {
        return issuerCode;
    }
}

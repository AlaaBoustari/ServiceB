package com.bankati.switching.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.bankati.switching.domain.BinRoute;

public interface BinRouteRepository extends JpaRepository<BinRoute, String> {

    @Query("select distinct r.issuerCode from BinRoute r")
    List<String> findIssuerCodes();
}

package com.bankati.tokenization.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.bankati.tokenization.domain.Resolution;

public interface ResolutionRepository extends JpaRepository<Resolution, UUID> {

    /** Ce cryptogramme a déjà servi pour un paiement. */
    boolean existsByTokenAndCounterAndReasonIsNull(String token, long counter);
}

package com.bankati.tokenization.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.bankati.tokenization.domain.CardToken;

public interface CardTokenRepository extends JpaRepository<CardToken, String> {
}

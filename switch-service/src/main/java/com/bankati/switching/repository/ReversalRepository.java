package com.bankati.switching.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import com.bankati.switching.domain.Reversal;

import jakarta.persistence.LockModeType;

public interface ReversalRepository extends JpaRepository<Reversal, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Reversal r where r.transactionId = :id")
    Optional<Reversal> findByIdForUpdate(UUID id);

    @Query("""
            select r.transactionId from Reversal r
            where r.confirmedAt is null and r.nextAttemptAt <= :now
            order by r.nextAttemptAt
            """)
    List<UUID> findDue(Instant now, Limit limit);

    long countByConfirmedAtIsNull();
}

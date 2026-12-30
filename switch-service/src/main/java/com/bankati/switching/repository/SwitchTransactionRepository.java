package com.bankati.switching.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import com.bankati.switching.domain.SwitchTransaction;

import jakarta.persistence.LockModeType;

public interface SwitchTransactionRepository extends JpaRepository<SwitchTransaction, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from SwitchTransaction t where t.id = :id")
    Optional<SwitchTransaction> findByIdForUpdate(UUID id);

    long countByPanFingerprintAndCreatedAtGreaterThanEqual(String panFingerprint, Instant since);

    /** Paiements ACCEPTÉS dans un autre pays. Les tentatives refusées ne doivent pas gêner le vrai porteur. */
    @Query("""
            select count(t) > 0 from SwitchTransaction t
            where t.panFingerprint = :panFingerprint and t.createdAt >= :since and t.merchantCountry <> :country
              and t.status in (com.bankati.switching.domain.TransactionStatus.AUTORISEE,
                               com.bankati.switching.domain.TransactionStatus.CAPTUREE,
                               com.bankati.switching.domain.TransactionStatus.REMBOURSEE)
            """)
    boolean paidInAnotherCountry(String panFingerprint, String country, Instant since);

    /** Demandes parties vers la banque, sans réponse ni annulation : B s'est arrêté entre les deux. */
    @Query("""
            select t.id from SwitchTransaction t
            where t.status = com.bankati.switching.domain.TransactionStatus.EN_ATTENTE
              and t.authorizationRequestedAt < :before
              and not exists (select 1 from Reversal r where r.transactionId = t.id)
            """)
    List<UUID> findInterrupted(Instant before, Limit limit);

    /**
     * Paiements au terminal reçus, mais jamais partis vers la banque : B s'est arrêté pendant ses contrôles.
     * En ligne, cette attente est normale : le client saisit son code. A annule après 10 minutes.
     */
    @Query("""
            select t.id from SwitchTransaction t
            where t.status = com.bankati.switching.domain.TransactionStatus.EN_ATTENTE
              and t.channel = com.bankati.switching.domain.Channel.TERMINAL
              and t.authorizationRequestedAt is null
              and t.createdAt < :before
            """)
    List<UUID> findNeverSent(Instant before, Limit limit);

    List<SwitchTransaction> findByOrderByCreatedAtDesc(Limit limit);
}

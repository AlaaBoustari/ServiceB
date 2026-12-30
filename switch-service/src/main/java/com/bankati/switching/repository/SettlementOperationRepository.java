package com.bankati.switching.repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import com.bankati.switching.clearing.ClearingLine;
import com.bankati.switching.domain.OperationStatus;
import com.bankati.switching.domain.SettlementOperation;

import jakarta.persistence.LockModeType;

public interface SettlementOperationRepository extends JpaRepository<SettlementOperation, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from SettlementOperation o where o.id = :id")
    Optional<SettlementOperation> findByIdForUpdate(UUID id);

    List<SettlementOperation> findByTransactionIdOrderByCreatedAt(UUID transactionId);

    @Query("""
            select o.id from SettlementOperation o
            where o.status = com.bankati.switching.domain.OperationStatus.EN_ATTENTE and o.nextAttemptAt <= :now
            order by o.nextAttemptAt
            """)
    List<UUID> findDue(Instant now, Limit limit);

    long countByStatus(OperationStatus status);

    /**
     * Opérations d'une journée pour une banque. Celles que la banque n'a pas encore confirmées y sont aussi :
     * le switch les a acceptées, il doit donc cet argent au commerçant.
     */
    @Query("""
            select new com.bankati.switching.clearing.ClearingLine(o.type, o.id, o.transactionId, o.amount, o.createdAt,
                                                                   t.maskedPan)
            from SettlementOperation o
            join SwitchTransaction t on t.id = o.transactionId
            join BinRoute r on r.bin = t.bin
            where o.clearingDate = :clearingDate and r.issuerCode = :issuerCode
              and o.status <> com.bankati.switching.domain.OperationStatus.REFUSE
            order by o.createdAt, o.id
            """)
    List<ClearingLine> findClearingLines(LocalDate clearingDate, String issuerCode);
}

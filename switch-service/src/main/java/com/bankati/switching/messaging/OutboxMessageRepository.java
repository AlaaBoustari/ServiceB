package com.bankati.switching.messaging;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface OutboxMessageRepository extends JpaRepository<OutboxMessage, UUID> {

    @Query("select m from OutboxMessage m where m.publishedAt is null and m.nextAttemptAt <= :now order by m.createdAt")
    List<OutboxMessage> findDue(Instant now, Limit limit);

    long countByPublishedAtIsNull();
}

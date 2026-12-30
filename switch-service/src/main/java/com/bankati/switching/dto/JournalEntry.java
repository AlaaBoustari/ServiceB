package com.bankati.switching.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.bankati.switching.domain.Channel;
import com.bankati.switching.domain.RefusalCode;
import com.bankati.switching.domain.TransactionStatus;

/** Une transaction et toutes ses étapes. Le numéro de carte est masqué. */
public record JournalEntry(UUID transactionId, TransactionStatus status, RefusalCode refusalCode, Long amount,
                           Channel channel, String merchantName, String maskedPan, Instant createdAt,
                           List<Step> steps) {

    public record Step(Instant at, String type, String detail) {
    }
}

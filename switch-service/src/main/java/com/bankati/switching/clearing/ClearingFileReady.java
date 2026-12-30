package com.bankati.switching.clearing;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Événement clearing.file.ready (contracts/EVENEMENTS.md). */
record ClearingFileReady(UUID eventId, Instant occurredAt, UUID fileId, LocalDate clearingDate, int lineCount,
                         String sha256) {

    static final String ROUTING_KEY = "clearing.file.ready";
}

package com.bankati.switching.clearing;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.bankati.switching.domain.Money;
import com.bankati.switching.domain.OperationType;

/** Écrit un fichier de compensation (format dans contracts/EVENEMENTS.md). */
final class ClearingFileWriter {

    private static final String VERSION = "1.0";

    private ClearingFileWriter() {
    }

    static ClearingFile write(LocalDate clearingDate, String acquirerCode, String issuerCode, List<ClearingLine> lines) {
        UUID id = UUID.randomUUID();
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        StringBuilder csv = new StringBuilder();
        row(csv, "H", VERSION, id, clearingDate, acquirerCode, issuerCode, now);
        long captures = 0;
        long refunds = 0;
        for (ClearingLine line : lines) {
            long amount = Money.toCents(line.amount());
            row(csv, "D", line.type(), line.operationId(), line.transactionId(), amount, "MAD",
                    line.at().truncatedTo(ChronoUnit.SECONDS), line.maskedPan());
            if (line.type() == OperationType.CAPTURE) {
                captures += amount;
            } else {
                refunds += amount;
            }
        }
        row(csv, "T", lines.size(), captures, refunds, captures - refunds);
        String content = csv.toString();
        return new ClearingFile(id, clearingDate, issuerCode, lines.size(), sha256(content), content, now);
    }

    private static void row(StringBuilder csv, Object... columns) {
        csv.append(Stream.of(columns).map(String::valueOf).collect(Collectors.joining(";"))).append('\n');
    }

    private static String sha256(String content) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 indisponible", ex);
        }
    }
}

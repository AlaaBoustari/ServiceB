package com.bankati.switching.clearing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.bankati.switching.domain.Money;
import com.bankati.switching.domain.OperationType;
import com.bankati.switching.messaging.Outbox;
import com.bankati.switching.repository.BinRouteRepository;
import com.bankati.switching.repository.SettlementOperationRepository;
import com.bankati.switching.service.TransactionJournal;
import com.bankati.switching.web.ClearingFileController;

class ClearingDeliveryTest {
    @Test
    void closeAnnouncesAFileThatTheIssuerCanDownloadWithMatchingTotalsAndChecksum() throws Exception {
        var date = LocalDate.of(2026, 12, 30);
        var at = Instant.parse("2026-12-30T20:00:00Z");
        var transaction = UUID.randomUUID();
        var refund = UUID.randomUUID();
        var calendar = mock(ClearingCalendarRepository.class);
        var day = new ClearingCalendar();
        day.openAfter(date.minusDays(1), date);
        when(calendar.findForUpdate()).thenReturn(day);
        var files = mock(ClearingFileRepository.class);
        when(files.save(any(ClearingFile.class))).thenAnswer(call -> call.getArgument(0));
        var operations = mock(SettlementOperationRepository.class);
        var bins = mock(BinRouteRepository.class);
        when(bins.findIssuerCodes()).thenReturn(List.of("BANQUE_C"));
        when(operations.findClearingLines(date, "BANQUE_C")).thenReturn(List.of(
                new ClearingLine(OperationType.CAPTURE, transaction, transaction, Money.fromCents(5000), at, "999901******1234"),
                new ClearingLine(OperationType.REMBOURSEMENT, refund, transaction, Money.fromCents(1200), at, "999901******1234")));
        var outbox = mock(Outbox.class);
        var store = new ClearingStore(calendar, files, operations, bins, outbox, mock(TransactionJournal.class),
                new ClearingProperties(LocalTime.of(23, 0), "BANQUE_A"));

        assertThat(store.close(date, date.plusDays(1), false)).isTrue();
        assertThat(store.close(date, date.plusDays(1), false)).isFalse();
        var saved = ArgumentCaptor.forClass(ClearingFile.class);
        var announced = ArgumentCaptor.forClass(ClearingFileReady.class);
        verify(files).save(saved.capture());
        verify(outbox).add(any(UUID.class), eq("clearing.file.ready"), announced.capture());
        var event = announced.getValue();
        when(files.findById(event.fileId())).thenReturn(Optional.of(saved.getValue()));

        var response = new ClearingFileController(files).download(event.fileId());
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(new String(response.getBody(), StandardCharsets.UTF_8).lines().toList())
                .containsExactly(
                        "H;1.0;" + event.fileId() + ";" + date + ";BANQUE_A;BANQUE_C;" + event.occurredAt(),
                        "D;CAPTURE;" + transaction + ";" + transaction + ";5000;MAD;" + at + ";999901******1234",
                        "D;REMBOURSEMENT;" + refund + ";" + transaction + ";1200;MAD;" + at + ";999901******1234",
                        "T;2;5000;1200;3800");
        var checksum = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(response.getBody()));
        assertThat(event.lineCount()).isEqualTo(2);
        assertThat(event.sha256()).isEqualTo(checksum);
        assertThat(response.getHeaders().getFirst("X-Content-SHA256")).isEqualTo(checksum);
    }
}

package com.bankati.switching.clearing;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.bankati.switching.messaging.Outbox;
import com.bankati.switching.repository.BinRouteRepository;
import com.bankati.switching.repository.SettlementOperationRepository;
import com.bankati.switching.service.TransactionJournal;

@Component
public class ClearingStore {

    private static final Logger log = LoggerFactory.getLogger(ClearingStore.class);

    private final ClearingCalendarRepository calendar;
    private final ClearingFileRepository files;
    private final SettlementOperationRepository operations;
    private final BinRouteRepository binRoutes;
    private final Outbox outbox;
    private final TransactionJournal journal;
    private final ClearingProperties properties;

    public ClearingStore(ClearingCalendarRepository calendar, ClearingFileRepository files,
                         SettlementOperationRepository operations, BinRouteRepository binRoutes, Outbox outbox,
                         TransactionJournal journal, ClearingProperties properties) {
        this.calendar = calendar;
        this.files = files;
        this.operations = operations;
        this.binRoutes = binRoutes;
        this.outbox = outbox;
        this.journal = journal;
        this.properties = properties;
    }

    @Transactional(readOnly = true)
    public LocalDate openDate() {
        return calendar.findAll().getFirst().getOpenDate();
    }

    /**
     * Ferme la journée ouverte : un fichier par banque, une annonce par fichier, puis la journée suivante s'ouvre.
     * Tout est dans une seule transaction : il n'existe jamais de journée fermée sans fichier ni annonce.
     *
     * @param earliestNext première journée que l'on peut encore ouvrir
     * @param forgetOne    pour la démonstration : la dernière opération est oubliée dans le fichier
     * @return faux si une autre clôture vient de fermer cette journée
     */
    @Transactional
    public boolean close(LocalDate date, LocalDate earliestNext, boolean forgetOne) {
        ClearingCalendar open = calendar.findForUpdate();
        if (!open.getOpenDate().equals(date)) {
            return false;
        }
        for (String issuer : binRoutes.findIssuerCodes()) {
            List<ClearingLine> lines = operations.findClearingLines(date, issuer);
            if (forgetOne && !lines.isEmpty()) {
                ClearingLine forgotten = lines.getLast();
                lines = lines.subList(0, lines.size() - 1);
                journal.record(forgotten.transactionId(), "PANNE_SIMULEE",
                        forgotten.type() + " oubliée dans le fichier du " + date);
            }
            ClearingFile file = files.save(ClearingFileWriter.write(date, properties.acquirerCode(), issuer, lines));
            UUID eventId = UUID.randomUUID();
            outbox.add(eventId, ClearingFileReady.ROUTING_KEY, new ClearingFileReady(eventId, file.getCreatedAt(),
                    file.getId(), date, file.getLineCount(), file.getSha256()));
            log.info("Fichier de compensation {} journée={} banque={} lignes={}", file.getId(), date, issuer,
                    file.getLineCount());
        }
        open.openAfter(date, earliestNext);
        return true;
    }
}

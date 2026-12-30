package com.bankati.switching.clearing;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** Ferme la journée de compensation à l'heure prévue, ou plus tôt à la demande de l'enseignant. */
@Service
public class ClearingService {

    private final ClearingStore store;
    private final ClearingProperties properties;

    public ClearingService(ClearingStore store, ClearingProperties properties) {
        this.store = store;
        this.properties = properties;
    }

    /** Vérifié chaque minute, et pas une seule fois à 23:00 : une clôture manquée est rattrapée au redémarrage. */
    @Scheduled(fixedDelay = 60_000)
    public void closeDue() {
        LocalDate open = store.openDate();
        LocalDate firstNotClosed = firstNotClosed();
        if (open.isBefore(firstNotClosed)) {
            store.close(open, firstNotClosed, false);
        }
    }

    public void closeNow(boolean forgetOne) {
        LocalDate open = store.openDate();
        store.close(open, firstNotClosed(), forgetOne);
    }

    /** Aujourd'hui avant l'heure de clôture, demain après. */
    private LocalDate firstNotClosed() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        return now.toLocalTime().isBefore(properties.closingTime()) ? now.toLocalDate() : now.toLocalDate().plusDays(1);
    }
}

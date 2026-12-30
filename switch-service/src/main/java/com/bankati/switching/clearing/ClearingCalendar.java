package com.bankati.switching.clearing;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Journée de compensation ouverte. Il n'y a qu'une ligne dans cette table. */
@Entity
@Table(name = "clearing_calendar")
public class ClearingCalendar {

    @Id
    private Short id;

    @Column(name = "open_date", nullable = false)
    private LocalDate openDate;

    protected ClearingCalendar() {
        // requis par JPA
    }

    /**
     * Ouvre la journée suivante. Si le switch est resté arrêté plusieurs jours, on saute les jours passés :
     * aucune opération ne peut leur appartenir, puisque c'est lui qui donne les dates.
     */
    public void openAfter(LocalDate closed, LocalDate earliest) {
        LocalDate next = closed.plusDays(1);
        this.openDate = next.isBefore(earliest) ? earliest : next;
    }

    public LocalDate getOpenDate() {
        return openDate;
    }
}

package com.bankati.switching.clearing;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import jakarta.persistence.LockModeType;

public interface ClearingCalendarRepository extends JpaRepository<ClearingCalendar, Short> {

    /** Verrou partagé : plusieurs opérations en même temps, mais pas pendant une clôture. */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select c from ClearingCalendar c")
    ClearingCalendar findForShare();

    /** Verrou exclusif : la clôture attend les opérations en cours d'enregistrement, puis bloque les suivantes. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from ClearingCalendar c")
    ClearingCalendar findForUpdate();
}

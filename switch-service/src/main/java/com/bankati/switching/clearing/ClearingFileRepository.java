package com.bankati.switching.clearing;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClearingFileRepository extends JpaRepository<ClearingFile, UUID> {

    List<ClearingFile> findByClearingDate(LocalDate clearingDate);

    List<ClearingFile> findByOrderByClearingDateDesc(Limit limit);
}

package com.bankati.switching.dto;

import java.time.LocalDate;
import java.util.List;

/** État de la compensation pour l'écran de l'enseignant. */
public record ClearingStateView(LocalDate openDate, long pendingOperations, long pendingMessages,
                                List<ClearingFileView> files) {
}

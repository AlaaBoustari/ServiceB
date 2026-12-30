package com.bankati.switching.dto;

import java.time.LocalDate;
import java.util.UUID;

import com.bankati.switching.clearing.ClearingFile;

public record ClearingFileView(UUID fileId, LocalDate clearingDate, int lineCount, String sha256) {

    public static ClearingFileView of(ClearingFile file) {
        return new ClearingFileView(file.getId(), file.getClearingDate(), file.getLineCount(), file.getSha256());
    }
}

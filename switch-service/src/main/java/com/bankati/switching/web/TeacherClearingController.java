package com.bankati.switching.web;

import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.bankati.switching.clearing.ClearingFile;
import com.bankati.switching.clearing.ClearingFileRepository;
import com.bankati.switching.clearing.ClearingService;
import com.bankati.switching.clearing.ClearingStore;
import com.bankati.switching.domain.OperationStatus;
import com.bankati.switching.dto.ClearingFileView;
import com.bankati.switching.dto.ClearingStateView;
import com.bankati.switching.dto.ClosingRequest;
import com.bankati.switching.exception.BusinessException;
import com.bankati.switching.messaging.OutboxMessageRepository;
import com.bankati.switching.repository.SettlementOperationRepository;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/** Démonstration de la compensation, sans attendre 23:00. */
@RestController
@RequestMapping("/api/switch/clearing")
@PreAuthorize("hasRole('ENSEIGNANT')")
@Tag(name = "Enseignant")
public class TeacherClearingController {

    private final ClearingService clearing;
    private final ClearingStore store;
    private final ClearingFileRepository files;
    private final SettlementOperationRepository operations;
    private final OutboxMessageRepository messages;

    public TeacherClearingController(ClearingService clearing, ClearingStore store, ClearingFileRepository files,
                                     SettlementOperationRepository operations, OutboxMessageRepository messages) {
        this.clearing = clearing;
        this.store = store;
        this.files = files;
        this.operations = operations;
        this.messages = messages;
    }

    @GetMapping
    @Operation(summary = "Journée ouverte, opérations en attente et derniers fichiers")
    public ClearingStateView state() {
        return new ClearingStateView(store.openDate(), operations.countByStatus(OperationStatus.EN_ATTENTE),
                messages.countByPublishedAtIsNull(),
                files.findByOrderByClearingDateDesc(Limit.of(5)).stream().map(ClearingFileView::of).toList());
    }

    @PostMapping("/closings")
    @Operation(summary = "Clôturer la journée maintenant")
    public ClearingStateView close(@Valid @RequestBody ClosingRequest request) {
        clearing.closeNow(request.forgetOne());
        return state();
    }

    @GetMapping(path = "/files/{fileId}", produces = "text/plain;charset=UTF-8")
    @Operation(summary = "Lire un fichier de compensation. Les numéros de carte y sont masqués")
    public String content(@PathVariable UUID fileId) {
        return files.findById(fileId).map(ClearingFile::getContent)
                .orElseThrow(() -> BusinessException.notFound("Fichier de compensation inconnu"));
    }
}

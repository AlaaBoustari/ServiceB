package com.bankati.switching.web;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.bankati.switching.clearing.ClearingFile;
import com.bankati.switching.clearing.ClearingFileRepository;
import com.bankati.switching.dto.ClearingFileView;
import com.bankati.switching.exception.BusinessException;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/** Appels de la banque émettrice (contracts/clearing-api.yaml). SecurityConfig n'accepte que issuer-service. */
@RestController
@RequestMapping("/internal/clearing-files")
@Tag(name = "Compensation")
public class ClearingFileController {

    private static final MediaType CSV = new MediaType("text", "csv", StandardCharsets.UTF_8);

    private final ClearingFileRepository files;

    public ClearingFileController(ClearingFileRepository files) {
        this.files = files;
    }

    @GetMapping("/{fileId}")
    @Operation(summary = "Télécharger un fichier de compensation")
    public ResponseEntity<byte[]> download(@PathVariable UUID fileId) {
        ClearingFile file = files.findById(fileId)
                .orElseThrow(() -> BusinessException.notFound("Fichier de compensation inconnu"));
        return ResponseEntity.ok().contentType(CSV).header("X-Content-SHA256", file.getSha256())
                .body(file.getContent().getBytes(StandardCharsets.UTF_8));
    }

    @GetMapping
    @Operation(summary = "Fichiers d'une journée, si l'annonce RabbitMQ s'est perdue")
    public List<ClearingFileView> findByDate(@RequestParam LocalDate clearingDate) {
        return files.findByClearingDate(clearingDate).stream().map(ClearingFileView::of).toList();
    }
}

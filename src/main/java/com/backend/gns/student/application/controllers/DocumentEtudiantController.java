package com.backend.gns.student.application.controllers;

import com.backend.gns.core.parametrage.domain.enums.TypeDocument;
import com.backend.gns.student.application.dtos.responses.DocumentEtudiantResponse; // Import spécifique
import com.backend.gns.student.domain.services.DocumentEtudiantService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/students/documents")
@Tag(name = "DOCUMENT_ETUDIANT", description = "Gestion des documents étudiants")
@RequiredArgsConstructor
public class DocumentEtudiantController {

    private final DocumentEtudiantService documentService;

    @PostMapping("/upload")
    @Operation(summary = "Uploader un document pour une inscription")
    public ResponseEntity<?> uploadDocument(
            @RequestParam("fichier") MultipartFile fichier,
            @RequestParam("studentTrackingId") UUID studentTrackingId,
            @RequestParam(value = "inscriptionTrackingId", required = false) UUID inscriptionTrackingId,
            @RequestParam("typeDocument") TypeDocument typeDocument) {
        try {
            // Le service renvoie maintenant DocumentEtudiantResponse
            DocumentEtudiantResponse response = documentService.uploadDocument(fichier, studentTrackingId, inscriptionTrackingId, typeDocument);
            return ResponseEntity.status(HttpStatus.CREATED).body(response);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "UPLOAD_FAILED", "message", e.getMessage()));
        }
    }

    @GetMapping("/inscription/{inscriptionId}")
    public ResponseEntity<Page<DocumentEtudiantResponse>> findByInscriptionId(@PathVariable UUID inscriptionId, Pageable pageable) {
        return ResponseEntity.ok(documentService.findByInscriptionId(inscriptionId, pageable));
    }

    @GetMapping("/student/{studentId}")
    @Operation(summary = "Récupérer la liste des documents d'un étudiant par son trackingId")
    public ResponseEntity<java.util.List<DocumentEtudiantResponse>> findByStudentId(@PathVariable UUID studentId) {
        return ResponseEntity.ok(documentService.getDocumentsByStudent(studentId));
    }

    @GetMapping("/{trackingId}")
    public ResponseEntity<DocumentEtudiantResponse> findByTrackingId(@PathVariable UUID trackingId) {
        return documentService.findByTrackingId(trackingId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PatchMapping("/{trackingId}/status")
    @PreAuthorize("hasRole('ADMIN_BANQUE')")
    @Operation(summary = "Mettre à jour le statut d'un document étudiant (VALIDE / REJETE)")
    public ResponseEntity<DocumentEtudiantResponse> updateDocumentStatus(
            @PathVariable UUID trackingId,
            @RequestParam com.backend.gns.core.parametrage.domain.enums.StatutDocument status,
            @RequestParam(required = false) String rejectionReason) {
        DocumentEtudiantResponse response = documentService.updateDocumentStatus(trackingId, status, rejectionReason);
        return ResponseEntity.ok(response);
    }
}
package com.backend.gns.commerce.application.controllers;

import com.backend.gns.commerce.application.dtos.requests.TransactionRequest;
import com.backend.gns.commerce.domain.services.TransactionService;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/transactions")
@RequiredArgsConstructor
public class TransactionController {

    private final TransactionService transactionService;

    @PostMapping
    public ResponseEntity<?> createPayment(@RequestBody TransactionRequest request) {
        try {
            return ResponseEntity.ok(transactionService.createPayment(request));
        } catch (EntityNotFoundException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "NOT_FOUND", "message", e.getMessage() != null ? e.getMessage() : "Ressource introuvable"));
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", "PAYMENT_FAILED", "message", e.getMessage() != null ? e.getMessage() : "Paiement refusé"));
        }
    }

    @GetMapping("/stats/global")
    public ResponseEntity<com.backend.gns.commerce.application.dtos.responses.TransactionStatsResponse> getGlobalStats() {
        return ResponseEntity.ok(transactionService.getGlobalStats());
    }

    @GetMapping("/{trackingId}")
    public ResponseEntity<?> findByTrackingId(@PathVariable UUID trackingId) {
        return transactionService.findByTrackingId(trackingId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping
    public ResponseEntity<?> findAll(Pageable pageable) {
        return ResponseEntity.ok(transactionService.findAll(pageable));
    }

    @GetMapping("/boutique/{boutiqueId}")
    public ResponseEntity<?> findByBoutiqueId(@PathVariable UUID boutiqueId, Pageable pageable) {
        return ResponseEntity.ok(transactionService.findByBoutiqueId(boutiqueId, pageable));
    }

    @GetMapping("/student/{studentId}")
    public ResponseEntity<?> findByStudentId(@PathVariable UUID studentId, Pageable pageable) {
        return ResponseEntity.ok(transactionService.findByStudentId(studentId, pageable));
    }

    @GetMapping("/liquidation/{liquidationId}")
    public ResponseEntity<?> findByLiquidationId(@PathVariable UUID liquidationId) {
        return ResponseEntity.ok(transactionService.findByLiquidationId(liquidationId));
    }

    @GetMapping("/student-liquidation/{studentLiquidationId}")
    public ResponseEntity<?> findByStudentLiquidationId(@PathVariable UUID studentLiquidationId) {
        return ResponseEntity.ok(transactionService.findByStudentLiquidationId(studentLiquidationId));
    }

    @GetMapping("/stats/chart")
    public ResponseEntity<?> getChartStats() {
        return ResponseEntity.ok(transactionService.getChartStats());
    }
}

package com.backend.gns.commerce.application.controllers;

import com.backend.gns.commerce.application.dtos.requests.LiquidationRequest;
import com.backend.gns.commerce.domain.services.LiquidationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/liquidations")
@RequiredArgsConstructor
public class LiquidationController {

    private final LiquidationService liquidationService;

    @PostMapping
    public ResponseEntity<?> create(@RequestBody LiquidationRequest request) {
        try {
            return ResponseEntity.ok(liquidationService.create(request));
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "LIQUIDATION_FAILED",
                    "message", e.getMessage() != null ? e.getMessage() : "Erreur lors de la création de la liquidation"));
        }
    }

    @GetMapping("/{trackingId}")
    public ResponseEntity<?> findByTrackingId(@PathVariable UUID trackingId) {
        return liquidationService.findByTrackingId(trackingId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/boutique/{boutiqueId}")
    public ResponseEntity<?> findByBoutiqueId(@PathVariable UUID boutiqueId) {
        return ResponseEntity.ok(liquidationService.findByBoutiqueId(boutiqueId));
    }

    @GetMapping("/stats/pending-total")
    public ResponseEntity<java.math.BigDecimal> getPendingTotal() {
        return ResponseEntity.ok(liquidationService.getPendingTotal());
    }

    @GetMapping("/all")
    public ResponseEntity<?> findAll(@RequestParam(required = false) UUID bankOperatorTrackingId) {
        return ResponseEntity.ok(liquidationService.findAll(bankOperatorTrackingId));
    }

    @GetMapping("/by-year/{scolariteYearTrackingId}")
    public ResponseEntity<?> findByYear(@PathVariable UUID scolariteYearTrackingId) {
        return ResponseEntity.ok(liquidationService.findByScolariteYear(scolariteYearTrackingId));
    }

    @PatchMapping("/{trackingId}/valider")
    public ResponseEntity<?> validerLiquidation(
            @PathVariable UUID trackingId, 
            @RequestParam String referenceVirement) {
        try {
            return ResponseEntity.ok(liquidationService.validerLiquidation(trackingId, referenceVirement));
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "LIQUIDATION_VALIDATION_FAILED",
                    "message", e.getMessage() != null ? e.getMessage() : "Erreur lors de la validation"));
        }
    }
}

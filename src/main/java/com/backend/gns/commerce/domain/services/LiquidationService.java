package com.backend.gns.commerce.domain.services;

import com.backend.gns.commerce.application.dtos.requests.LiquidationRequest;
import com.backend.gns.commerce.application.dtos.responses.LiquidationResponse;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LiquidationService {
    LiquidationResponse create(LiquidationRequest request);
    Optional<LiquidationResponse> findByTrackingId(UUID trackingId);
    List<LiquidationResponse> findByBoutiqueId(UUID boutiqueId);
    LiquidationResponse validerLiquidation(UUID trackingId, String referenceVirement);
    java.math.BigDecimal getPendingTotal();
    List<LiquidationResponse> findAll();
    List<LiquidationResponse> findAll(UUID bankOperatorTrackingId);
    List<LiquidationResponse> findByScolariteYear(UUID scolariteYearTrackingId);
}

package com.backend.gns.commerce.application.controllers;

import com.backend.gns.commerce.domain.services.BankPortalService;
import com.backend.gns.user.application.dtos.responses.BankFinancialSummaryResponse;
import com.backend.gns.user.application.dtos.responses.BanqueInfoResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;
import com.backend.gns.commerce.application.dtos.responses.BoutiqueLiquidationInfoResponse;
import com.backend.gns.commerce.application.dtos.responses.StudentLiquidationInfoResponse;
@RestController
@RequestMapping("/bank-portal")
@RequiredArgsConstructor
public class BankPortalController {

    private final BankPortalService bankPortalService;

    @GetMapping("/summary")
    public ResponseEntity<BankFinancialSummaryResponse> getFinancialSummary(
            @RequestParam UUID bankOperatorTrackingId,
            @RequestParam(required = false) UUID scolariteYearTrackingId) {
        return ResponseEntity.ok(bankPortalService.getFinancialSummary(bankOperatorTrackingId, scolariteYearTrackingId));
    }

    @GetMapping("/info")
    public ResponseEntity<BanqueInfoResponse> getBanqueInfo(
            @RequestParam UUID bankOperatorTrackingId) {
        return ResponseEntity.ok(bankPortalService.getBanqueInfo(bankOperatorTrackingId));
    }

    @GetMapping("/students")
    public ResponseEntity<List<StudentLiquidationInfoResponse>> getStudents(
            @RequestParam UUID bankOperatorTrackingId) {
        return ResponseEntity.ok(bankPortalService.getStudents(bankOperatorTrackingId));
    }

    @GetMapping("/boutiques")
    public ResponseEntity<List<BoutiqueLiquidationInfoResponse>> getBoutiques(
            @RequestParam UUID bankOperatorTrackingId) {
        return ResponseEntity.ok(bankPortalService.getBoutiques(bankOperatorTrackingId));
    }

    @GetMapping("/students/{studentTrackingId}/depenses")
    public ResponseEntity<List<com.backend.gns.commerce.application.dtos.responses.StudentDepenseResponse>> getStudentDepenses(
            @org.springframework.web.bind.annotation.PathVariable UUID studentTrackingId) {
        return ResponseEntity.ok(bankPortalService.getStudentDepenses(studentTrackingId));
    }

    @GetMapping("/merchants")
    public ResponseEntity<List<com.backend.gns.commerce.application.dtos.responses.MerchantKycInfoResponse>> getMerchants(
            @RequestParam UUID bankOperatorTrackingId) {
        return ResponseEntity.ok(bankPortalService.getMerchants(bankOperatorTrackingId));
    }

    @GetMapping("/transactions")
    public ResponseEntity<List<com.backend.gns.commerce.application.dtos.responses.TransactionResponse>> getTransactions(
            @RequestParam UUID bankOperatorTrackingId,
            @RequestParam(required = false) UUID scolariteYearTrackingId) {
        return ResponseEntity.ok(bankPortalService.getTransactions(bankOperatorTrackingId, scolariteYearTrackingId));
    }
}

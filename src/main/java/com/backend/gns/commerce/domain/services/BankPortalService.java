package com.backend.gns.commerce.domain.services;

import com.backend.gns.user.application.dtos.responses.BankFinancialSummaryResponse;
import com.backend.gns.user.application.dtos.responses.BanqueInfoResponse;

import com.backend.gns.commerce.application.dtos.responses.BoutiqueLiquidationInfoResponse;
import com.backend.gns.commerce.application.dtos.responses.MerchantKycInfoResponse;
import com.backend.gns.commerce.application.dtos.responses.StudentLiquidationInfoResponse;
import com.backend.gns.commerce.application.dtos.responses.TransactionResponse;

import java.util.List;
import java.util.UUID;
public interface BankPortalService {
    BankFinancialSummaryResponse getFinancialSummary(UUID bankOperatorTrackingId);
    BankFinancialSummaryResponse getFinancialSummary(UUID bankOperatorTrackingId, UUID scolariteYearTrackingId);
    BanqueInfoResponse getBanqueInfo(UUID bankOperatorTrackingId);
    List<StudentLiquidationInfoResponse> getStudents(UUID bankOperatorTrackingId);
    List<BoutiqueLiquidationInfoResponse> getBoutiques(UUID bankOperatorTrackingId);
    List<MerchantKycInfoResponse> getMerchants(UUID bankOperatorTrackingId);
    List<com.backend.gns.commerce.application.dtos.responses.StudentDepenseResponse> getStudentDepenses(UUID studentTrackingId);
    List<TransactionResponse> getTransactions(UUID bankOperatorTrackingId, UUID scolariteYearTrackingId);
}

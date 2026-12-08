package com.backend.gns.commerce.application.dtos.responses;

import com.backend.gns.commerce.domain.enums.TransactionStatut;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public record TransactionResponse(
    UUID trackingId,
    UUID senderTrackingId,
    UUID receiverTrackingId,
    String senderName,
    String receiverName,
    String studentMatricule,
    UUID bankTrackingId,
    String bankName,
    String bankCode,
    BigDecimal amount,
    BigDecimal amountDebited,
    BigDecimal amountCredited,
    BigDecimal totalCommission,
    BigDecimal gnsCommission,
    BigDecimal bankCommission,
    Boolean retrievedByBoutique,
    Boolean deductedFromStudentBourse,
    TransactionStatut status,
    LocalDateTime createdAt,
    UUID liquidationTrackingId
) {}

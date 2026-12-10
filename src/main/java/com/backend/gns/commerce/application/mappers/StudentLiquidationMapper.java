package com.backend.gns.commerce.application.mappers;

import com.backend.gns.commerce.application.dtos.responses.StudentLiquidationResponse;
import com.backend.gns.commerce.domain.models.StudentLiquidation;
import com.backend.gns.core.parametrage.infrastructure.repositories.CompteBancaireRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class StudentLiquidationMapper {

    private final CompteBancaireRepository compteBancaireRepository;

    public StudentLiquidationResponse toResponse(StudentLiquidation entity) {
        if (entity == null) {
            return null;
        }

        String studentName = "Inconnu";
        String studentNumber = null;
        String accountNumber = "Non renseigné";
        java.util.UUID studentTrackingId = null;
        java.util.UUID bankTrackingId = null;
        String bankName = null;
        if (entity.getStudent() != null) {
            studentName = (entity.getStudent().getFirstName() + " " + entity.getStudent().getLastName()).trim();
            studentNumber = entity.getStudent().getStudenNumber();
            studentTrackingId = entity.getStudent().getTrackingId();
            if (compteBancaireRepository != null && studentTrackingId != null) {
                var compteOpt = compteBancaireRepository.findByProprietaireTrackingId(studentTrackingId);
                if (compteOpt.isPresent()) {
                    var cb = compteOpt.get();
                    if (cb.getAccountNumber() != null) {
                        accountNumber = cb.getAccountNumber();
                    }
                    if (cb.getBank() != null) {
                        bankTrackingId = cb.getBank().getTrackingId();
                        bankName = cb.getBank().getName();
                    }
                }
            }
        }

        return new StudentLiquidationResponse(
            entity.getTrackingId(),
            studentTrackingId,
            studentName,
            studentNumber,
            accountNumber,
            entity.getAmountDeducted(),
            entity.getTrancheAmount(),
            entity.getReliquatAmount(),
            entity.getCreatedAt(),
            entity.getValidatedAt(),
            entity.getStatus(),
            bankTrackingId,
            bankName
        );
    }
}

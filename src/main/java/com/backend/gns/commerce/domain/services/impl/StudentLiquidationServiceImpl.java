package com.backend.gns.commerce.domain.services.impl;

import com.backend.gns.commerce.application.dtos.requests.StudentLiquidationRequest;
import com.backend.gns.commerce.application.dtos.responses.StudentLiquidationResponse;
import com.backend.gns.commerce.application.mappers.StudentLiquidationMapper;
import com.backend.gns.commerce.domain.enums.LiquidationStatut;
import com.backend.gns.commerce.domain.enums.TransactionStatut;
import com.backend.gns.commerce.domain.models.StudentLiquidation;
import com.backend.gns.commerce.domain.models.Transaction;
import com.backend.gns.commerce.domain.services.StudentLiquidationService;
import com.backend.gns.commerce.infrastructure.repositories.StudentLiquidationRepository;
import com.backend.gns.commerce.infrastructure.repositories.TransactionRepository;
import com.backend.gns.student.domain.models.Student;
import com.backend.gns.student.domain.models.ScolariteYear;
import com.backend.gns.student.infrastructure.repositories.StudentRepository;
import com.backend.gns.student.infrastructure.repositories.ScolariteYearRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.backend.gns.core.notification.domain.services.NotificationService;
import com.backend.gns.core.parametrage.domain.enums.TypeParametreGns;
import com.backend.gns.core.parametrage.domain.services.ParametreGnsService;
import com.backend.gns.user.domain.models.AdminBanque;
import com.backend.gns.user.infrastructure.repositories.UserRepository;

@Service
@RequiredArgsConstructor
public class StudentLiquidationServiceImpl implements StudentLiquidationService {

    private final StudentLiquidationRepository studentLiquidationRepository;
    private final StudentRepository studentRepository;
    private final ScolariteYearRepository scolariteYearRepository;
    private final TransactionRepository transactionRepository;
    private final StudentLiquidationMapper mapper;
    private final NotificationService notificationService;
    private final ParametreGnsService parametreGnsService;
    private final UserRepository userRepository;

    @Override
    @Transactional
    public StudentLiquidationResponse create(StudentLiquidationRequest request) {
        if(request.studentTrackingId() == null) {
            throw new RuntimeException("Le trackingId de l'étudiant est requis");
        }

        Student student = studentRepository.findByTrackingId(request.studentTrackingId())
                .orElseThrow(() -> new RuntimeException("Étudiant non trouvé"));

        if (student.getWallet() == null || student.getWallet().getStatus() != com.backend.gns.wallet.domain.enums.WalletStatus.ACTIF) {
            throw new IllegalStateException("Impossible de prélever : le portefeuille de l'étudiant n'est pas actif.");
        }

        ScolariteYear scolariteYear;
        if (request.scolariteYearTrackingId() != null) {
            scolariteYear = scolariteYearRepository.findByTrackingId(request.scolariteYearTrackingId())
                    .orElseThrow(() -> new RuntimeException("Année scolaire non trouvée"));
        } else {
            scolariteYear = scolariteYearRepository.findByIsOpenTrue()
                    .orElseThrow(() -> new RuntimeException("Aucune année scolaire active n'est ouverte."));
        }

        // Détermination du montant de la tranche de bourse (ex: 36 000 FCFA officiel)
        BigDecimal trancheAmount = BigDecimal.valueOf(36000);
        if (request.amountToDeduct() != null && request.amountToDeduct().compareTo(BigDecimal.ZERO) > 0) {
            trancheAmount = request.amountToDeduct();
        } else if (parametreGnsService != null) {
            try {
                BigDecimal paramVal = parametreGnsService.getValeurAsBigDecimal(TypeParametreGns.MONTANT_BOURSE_BASE);
                if (paramVal != null && paramVal.compareTo(BigDecimal.ZERO) > 0) {
                    trancheAmount = paramVal;
                }
            } catch (Exception ignored) {}
        }

        // Récupération des transactions d'achats non encore liquidées
        List<Transaction> pendingTransactions = transactionRepository
                .findBySenderTrackingIdAndStatusAndStudentLiquidationIsNull(request.studentTrackingId(), TransactionStatut.VALIDE);

        if (pendingTransactions.isEmpty()) {
            throw new IllegalStateException("Aucune dépense étudiante non prélevée à liquider.");
        }

        // Cumul progressif des achats jusqu'à concurrence de la tranche
        List<Transaction> transactionsToLiquidate = new java.util.ArrayList<>();
        BigDecimal totalAchatsDeduits = BigDecimal.ZERO;

        for (Transaction tx : pendingTransactions) {
            BigDecimal txAmount = tx.getAmountDebited() != null ? tx.getAmountDebited() : BigDecimal.ZERO;
            if (totalAchatsDeduits.add(txAmount).compareTo(trancheAmount) <= 0) {
                transactionsToLiquidate.add(tx);
                totalAchatsDeduits = totalAchatsDeduits.add(txAmount);
            }
        }

        // Calcul du reliquat restant pour l'étudiant
        BigDecimal reliquat = trancheAmount.subtract(totalAchatsDeduits);
        if (reliquat.compareTo(BigDecimal.ZERO) < 0) {
            reliquat = BigDecimal.ZERO;
        }

        StudentLiquidation liquidation = StudentLiquidation.builder()
                .trackingId(UUID.randomUUID())
                .scolariteYear(scolariteYear)
                .student(student)
                .amountDeducted(totalAchatsDeduits)
                .trancheAmount(trancheAmount)
                .reliquatAmount(reliquat)
                .createdAt(LocalDateTime.now())
                .status(LiquidationStatut.EN_ATTENTE)
                .build();
        
        StudentLiquidation savedLiquidation = studentLiquidationRepository.save(liquidation);

        for (Transaction t : transactionsToLiquidate) {
            t.setStudentLiquidation(savedLiquidation);
            t.setDeductedFromStudentBourse(true);
        }
        if (!transactionsToLiquidate.isEmpty()) {
            transactionRepository.saveAll(transactionsToLiquidate);
        }

        notificationService.createNotification(
            "Nouvelle Liquidation Tranche Étudiant",
            "Prélèvement généré par la banque pour " + student.getFirstName() + " " + student.getLastName() +
            " sur tranche de " + trancheAmount + " FCFA (Dépenses prélevées : " + totalAchatsDeduits + " FCFA, Reliquat : " + reliquat + " FCFA).",
            "ADMIN_GNS",
            "LIQUIDATION_STUDENT"
        );

        return mapper.toResponse(savedLiquidation);
    }

    @Override
    public Optional<StudentLiquidationResponse> findByTrackingId(UUID trackingId) {
        return studentLiquidationRepository.findByTrackingId(trackingId).map(mapper::toResponse);
    }

    @Override
    public List<StudentLiquidationResponse> findByStudentId(UUID studentId) {
        return List.of();
    }

    private UUID resolveOperatorBankId(UUID bankOperatorTrackingId) {
        if (bankOperatorTrackingId == null) {
            return null;
        }
        return userRepository.findByTrackingId(bankOperatorTrackingId)
                .filter(AdminBanque.class::isInstance)
                .map(AdminBanque.class::cast)
                .filter(admin -> admin.getBanque() != null)
                .map(admin -> admin.getBanque().getTrackingId())
                .orElse(null);
    }

    @Override
    public List<StudentLiquidationResponse> findAll() {
        return findAll(null);
    }

    @Override
    public List<StudentLiquidationResponse> findAll(UUID bankOperatorTrackingId) {
        UUID bankFilter = resolveOperatorBankId(bankOperatorTrackingId);
        return studentLiquidationRepository.findAll().stream()
                .sorted(Comparator.comparing(StudentLiquidation::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .map(mapper::toResponse)
                .filter(resp -> bankFilter == null || bankFilter.equals(resp.bankTrackingId()))
                .toList();
    }

    @Override
    public List<StudentLiquidationResponse> findPending() {
        return findPending(null);
    }

    @Override
    public List<StudentLiquidationResponse> findPending(UUID bankOperatorTrackingId) {
        UUID bankFilter = resolveOperatorBankId(bankOperatorTrackingId);
        return studentLiquidationRepository.findAll().stream()
                .filter(l -> l.getStatus() == LiquidationStatut.EN_ATTENTE)
                .sorted(Comparator.comparing(StudentLiquidation::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .map(mapper::toResponse)
                .filter(resp -> bankFilter == null || bankFilter.equals(resp.bankTrackingId()))
                .toList();
    }

    @Override
    public BigDecimal getPendingTotal() {
        return studentLiquidationRepository.findAll().stream()
                .filter(l -> l.getStatus() == LiquidationStatut.EN_ATTENTE)
                .map(StudentLiquidation::getAmountDeducted)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Override
    @Transactional
    public StudentLiquidationResponse validerLiquidation(UUID trackingId, String referenceVirement) {
        StudentLiquidation liquidation = studentLiquidationRepository.findByTrackingId(trackingId)
                .orElseThrow(() -> new RuntimeException("Prélèvement non trouvé"));
        
        liquidation.setStatus(LiquidationStatut.PAYE);
        liquidation.setValidatedAt(LocalDateTime.now());
        
        StudentLiquidation savedLiquidation = studentLiquidationRepository.save(liquidation);

        List<Transaction> transactions = transactionRepository.findByStudentLiquidation_TrackingId(savedLiquidation.getTrackingId());
        for (Transaction t : transactions) {
            t.setDeductedFromStudentBourse(true);
        }
        transactionRepository.saveAll(transactions);

        notificationService.createNotification(
            "Liquidation Étudiant Validée",
            "La liquidation étudiant d'un montant de " + savedLiquidation.getAmountDeducted() + " FCFA a été validée par la Banque.",
            "ADMIN_GNS",
            "LIQUIDATION_STUDENT"
        );

        return mapper.toResponse(savedLiquidation);
    }

    @Override
    public List<StudentLiquidationResponse> findByScolariteYear(UUID scolariteYearTrackingId) {
        return studentLiquidationRepository.findByScolariteYear_TrackingId(scolariteYearTrackingId).stream()
                .map(mapper::toResponse)
                .toList();
    }
}

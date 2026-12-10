package com.backend.gns.commerce.domain.services.impl;

import com.backend.gns.commerce.application.dtos.responses.BoutiqueLiquidationInfoResponse;
import com.backend.gns.commerce.application.dtos.responses.MerchantKycInfoResponse;
import com.backend.gns.commerce.application.dtos.responses.StudentDepenseResponse;
import com.backend.gns.commerce.application.dtos.responses.StudentLiquidationInfoResponse;
import com.backend.gns.commerce.application.dtos.responses.TransactionResponse;
import com.backend.gns.commerce.application.mappers.TransactionMapper;
import com.backend.gns.commerce.domain.enums.TransactionStatut;
import com.backend.gns.commerce.domain.models.Transaction;
import com.backend.gns.commerce.domain.services.BankPortalService;
import com.backend.gns.commerce.infrastructure.repositories.BoutiqueRepository;
import com.backend.gns.commerce.infrastructure.repositories.MerchantRepository;
import com.backend.gns.commerce.infrastructure.repositories.TransactionRepository;
import com.backend.gns.core.exception.ResourceNotFoundException;
import com.backend.gns.core.parametrage.domain.enums.ProprietaireType;
import com.backend.gns.core.parametrage.domain.models.Banque;
import com.backend.gns.core.parametrage.domain.models.CompteBancaire;
import com.backend.gns.core.parametrage.infrastructure.repositories.CompteBancaireRepository;
import com.backend.gns.student.domain.models.InscriptionAnnuelle;
import com.backend.gns.student.domain.models.Student;
import com.backend.gns.student.infrastructure.repositories.InscriptionAnnuelleRepository;
import com.backend.gns.student.infrastructure.repositories.StudentRepository;
import com.backend.gns.user.application.dtos.responses.BankFinancialSummaryResponse;
import com.backend.gns.user.application.dtos.responses.BanqueInfoResponse;
import com.backend.gns.user.domain.models.AdminBanque;
import com.backend.gns.user.infrastructure.repositories.UserRepository;
import com.backend.gns.wallet.domain.enums.VersementStatut;
import com.backend.gns.wallet.domain.enums.VersementType;
import com.backend.gns.wallet.domain.models.Versement;
import com.backend.gns.wallet.infrastructure.repositories.VersementRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class BankPortalServiceImpl implements BankPortalService {

    private final TransactionRepository transactionRepository;
    private final UserRepository userRepository;
    private final CompteBancaireRepository compteBancaireRepository;
    private final StudentRepository studentRepository;
    private final BoutiqueRepository boutiqueRepository;
    private final MerchantRepository merchantRepository;
    private final com.backend.gns.student.domain.services.ScolariteYearService scolariteYearService;
    private final VersementRepository versementRepository;
    private final InscriptionAnnuelleRepository inscriptionAnnuelleRepository;
    private final TransactionMapper transactionMapper;

    private Banque resolveBankOrThrow(UUID bankOperatorTrackingId) {
        var user = userRepository.findByTrackingId(bankOperatorTrackingId)
                .orElseThrow(() -> new ResourceNotFoundException("Bank Operator not found"));
        if (!(user instanceof AdminBanque admin) || admin.getBanque() == null) {
            throw new ResourceNotFoundException("Bank not associated with operator");
        }
        return admin.getBanque();
    }

    private Set<UUID> getOwnerIdsForBank(ProprietaireType ownerType, UUID bankTrackingId) {
        return compteBancaireRepository.findAllByOwnerTypeAndBank_TrackingId(ownerType, bankTrackingId).stream()
                .map(CompteBancaire::getProprietaire)
                .filter(Objects::nonNull)
                .map(com.backend.gns.user.domain.models.User::getTrackingId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
    }

    private LocalDateTime[] resolvePeriod(UUID scolariteYearTrackingId) {
        LocalDateTime start;
        LocalDateTime end;

        if (scolariteYearTrackingId != null) {
            var yearOpt = scolariteYearService.findByTrackingId(scolariteYearTrackingId);
            if (yearOpt.isPresent()) {
                var year = yearOpt.get();
                start = year.startDate().atStartOfDay();
                end = year.endDate().atTime(23, 59, 59);
            } else {
                start = LocalDateTime.now().withDayOfYear(1).withHour(0).withMinute(0).withSecond(0);
                end = start.plusYears(1).minusNanos(1);
            }
        } else {
            var activeYearOpt = scolariteYearService.findActiveYear();
            if (activeYearOpt.isPresent()) {
                var year = activeYearOpt.get();
                start = year.startDate().atStartOfDay();
                end = year.endDate().atTime(23, 59, 59);
            } else {
                start = LocalDateTime.now().withDayOfYear(1).withHour(0).withMinute(0).withSecond(0);
                end = start.plusYears(1).minusNanos(1);
            }
        }

        return new LocalDateTime[]{start, end};
    }

    @Override
    @Transactional(readOnly = true)
    public BankFinancialSummaryResponse getFinancialSummary(UUID bankOperatorTrackingId) {
        return getFinancialSummary(bankOperatorTrackingId, null);
    }

    @Override
    @Transactional(readOnly = true)
    public BankFinancialSummaryResponse getFinancialSummary(UUID bankOperatorTrackingId, UUID scolariteYearTrackingId) {
        log.info("Fetching financial summary for bank operator {} and scolariteYear {}", bankOperatorTrackingId, scolariteYearTrackingId);

        Banque banque = resolveBankOrThrow(bankOperatorTrackingId);
        UUID bankTrackingId = banque.getTrackingId();
        Set<UUID> bankStudentIds = getOwnerIdsForBank(ProprietaireType.STUDENT, bankTrackingId);
        Set<UUID> bankMerchantIds = getOwnerIdsForBank(ProprietaireType.MERCHANT, bankTrackingId);

        LocalDateTime[] period = resolvePeriod(scolariteYearTrackingId);
        LocalDateTime start = period[0];
        LocalDateTime end = period[1];

        List<Transaction> yearValidTxs = transactionRepository.findByCreatedAtBetween(start, end).stream()
                .filter(t -> t.getStatus() == TransactionStatut.VALIDE)
                .toList();

        List<Transaction> bankStudentTxs = yearValidTxs.stream()
                .filter(t -> t.getSender() != null && bankStudentIds.contains(t.getSender().getTrackingId()))
                .toList();

        // Total débité aux étudiants de cette banque (achat + frais de service 1%)
        BigDecimal totalDepenses = bankStudentTxs.stream()
                .map(t -> t.getAmountDebited() != null ? t.getAmountDebited() : (t.getAmount() != null ? t.getAmount() : BigDecimal.ZERO))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal bankCommissions = bankStudentTxs.stream()
                .map(t -> t.getBankCommission() != null ? t.getBankCommission() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal gnsCommissions = bankStudentTxs.stream()
                .map(t -> t.getGnsCommission() != null ? t.getGnsCommission() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal netCommercants = yearValidTxs.stream()
                .filter(t -> !Boolean.TRUE.equals(t.getRetrievedByBoutique()))
                .filter(t -> t.getReceiver() != null && t.getReceiver().getMerchant() != null
                        && bankMerchantIds.contains(t.getReceiver().getMerchant().getTrackingId()))
                .map(t -> t.getAmountCredited() != null ? t.getAmountCredited() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Set<UUID> bankStudentWalletIds = studentRepository.findAll().stream()
                .filter(s -> bankStudentIds.contains(s.getTrackingId()) && s.getWallet() != null && s.getWallet().getTrackingId() != null)
                .map(s -> s.getWallet().getTrackingId())
                .collect(Collectors.toSet());

        BigDecimal totalSubventionsVersees = BigDecimal.ZERO;
        if (!bankStudentWalletIds.isEmpty()) {
            totalSubventionsVersees = versementRepository.findByDateVersementBetween(start, end).stream()
                    .filter(v -> v.getStatut() == VersementStatut.VALIDEE)
                    .filter(v -> v.getTypeVersement() == VersementType.BOURSE_INITIALE)
                    .filter(v -> v.getWallet() != null && bankStudentWalletIds.contains(v.getWallet().getTrackingId()))
                    .map(Versement::getMontantVerse)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        BigDecimal totalScolarite = BigDecimal.ZERO;

        java.util.List<BigDecimal> monthlyProfits = new java.util.ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            final int month = i;
            BigDecimal monthProfit = bankStudentTxs.stream()
                    .filter(t -> t.getCreatedAt() != null && t.getCreatedAt().getMonthValue() == month)
                    .map(t -> t.getBankCommission() != null ? t.getBankCommission() : BigDecimal.ZERO)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            monthlyProfits.add(monthProfit);
        }

        return BankFinancialSummaryResponse.builder()
                .totalNetCommercants(netCommercants)
                .totalCommissionsBanque(bankCommissions)
                .totalCommissionsAchats(gnsCommissions)
                .totalDepensesAchats(totalDepenses)
                .totalScolariteUniversites(totalScolarite)
                .totalSubventionsVersees(totalSubventionsVersees)
                .nombreTransactions((long) bankStudentTxs.size())
                .nombreEtudiants((long) bankStudentIds.size())
                .nombreMarchands((long) bankMerchantIds.size())
                .monthlyProfits(monthlyProfits)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public BanqueInfoResponse getBanqueInfo(UUID bankOperatorTrackingId) {
        log.info("Fetching bank info for operator {}", bankOperatorTrackingId);
        Banque banque = resolveBankOrThrow(bankOperatorTrackingId);

        String compteCentralGns = compteBancaireRepository.findByOwnerTypeAndBank(ProprietaireType.GNS, banque)
                .map(compte -> compte.getAccountNumber())
                .orElse(null);

        return BanqueInfoResponse.builder()
                .trackingId(banque.getTrackingId())
                .code(banque.getCode())
                .nom(banque.getName())
                .compteCentralGns(compteCentralGns)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<StudentLiquidationInfoResponse> getStudents(UUID bankOperatorTrackingId) {
        log.info("Fetching students for bank operator {}", bankOperatorTrackingId);
        Banque banque = resolveBankOrThrow(bankOperatorTrackingId);
        Set<UUID> bankStudentIds = getOwnerIdsForBank(ProprietaireType.STUDENT, banque.getTrackingId());

        return studentRepository.findAll().stream()
                .filter(s -> bankStudentIds.contains(s.getTrackingId()))
                .map(s -> {
                    String numeroCompte = compteBancaireRepository.findByProprietaireTrackingId(s.getTrackingId())
                            .map(cb -> cb.getAccountNumber())
                            .orElse("Non renseigné");

                    List<Transaction> validTxs = transactionRepository.findBySenderTrackingId(s.getTrackingId()).stream()
                            .filter(t -> t.getStatus() == TransactionStatut.VALIDE)
                            .toList();

                    BigDecimal depensesStudCash = validTxs.stream()
                            .map(t -> t.getAmountDebited() != null ? t.getAmountDebited() : (t.getAmount() != null ? t.getAmount() : BigDecimal.ZERO))
                            .reduce(BigDecimal.ZERO, BigDecimal::add);

                    InscriptionAnnuelle inscription = inscriptionAnnuelleRepository.findByStudentAndScolariteYear_IsOpenTrue(s)
                            .orElseGet(() -> inscriptionAnnuelleRepository.findByStudent_TrackingId(s.getTrackingId()).stream()
                                    .findFirst()
                                    .orElse(null));

                    List<Versement> versements = (s.getWallet() != null && s.getWallet().getTrackingId() != null)
                            ? versementRepository.findLatestByWalletAndStatutAndType(
                                    s.getWallet().getTrackingId(),
                                    VersementStatut.VALIDEE,
                                    VersementType.BOURSE_INITIALE)
                            : List.of();

                    BigDecimal bourseTotale = versements.stream()
                            .map(Versement::getMontantVerse)
                            .filter(Objects::nonNull)
                            .reduce(BigDecimal.ZERO, BigDecimal::add);

                    String typeBourse = (inscription != null && inscription.getScholarshipType() != null)
                            ? inscription.getScholarshipType().name()
                            : "AUCUNE";

                    String statutInscription = (inscription != null && inscription.getStatus() != null)
                            ? inscription.getStatus().name()
                            : "NON_INSCRIT";

                    boolean inscritDefinitif = inscription != null && inscription.getStatus() != null
                            && ("ACTIVE".equals(inscription.getStatus().name()) || "VALIDE".equals(inscription.getStatus().name()));

                    BigDecimal budgetAlloue = (inscription != null && inscription.getAllocatedBudget() != null)
                            ? inscription.getAllocatedBudget()
                            : BigDecimal.ZERO;

                    String universiteNom = (s.getUniversite() != null && s.getUniversite().getFullName() != null)
                            ? s.getUniversite().getFullName()
                            : "Non renseignée";

                    String kycStatus = s.getKycStatus() != null ? s.getKycStatus().name() : "EN_ATTENTE";

                    return StudentLiquidationInfoResponse.builder()
                            .studentTrackingId(s.getTrackingId())
                            .nom(s.getLastName())
                            .prenom(s.getFirstName())
                            .numEtudiant(s.getStudenNumber())
                            .bourseTotale(bourseTotale)
                            .depensesStudCash(depensesStudCash)
                            .resteAPayer(s.getWallet() != null ? s.getWallet().getBalance() : BigDecimal.ZERO)
                            .virementEffectue(!versements.isEmpty())
                            .typeBourse(typeBourse)
                            .urlSoucheTamponnee(null)
                            .inscritAnnuel(inscription != null)
                            .inscritDefinitif(inscritDefinitif)
                            .walletTrackingId(s.getWallet() != null ? s.getWallet().getTrackingId() : null)
                            .walletStatus(s.getWallet() != null && s.getWallet().getStatus() != null ? s.getWallet().getStatus().name() : "ACTIF")
                            .numeroCompte(numeroCompte)
                            .email(s.getEmail())
                            .phoneNumber(s.getPhoneNumber())
                            .universiteNom(universiteNom)
                            .kycStatus(kycStatus)
                            .statutInscription(statutInscription)
                            .budgetAlloue(budgetAlloue)
                            .nombreTransactions((long) validTxs.size())
                            .build();
                }).collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<BoutiqueLiquidationInfoResponse> getBoutiques(UUID bankOperatorTrackingId) {
        log.info("Fetching boutiques for bank operator {}", bankOperatorTrackingId);
        Banque banque = resolveBankOrThrow(bankOperatorTrackingId);
        Set<UUID> bankMerchantIds = getOwnerIdsForBank(ProprietaireType.MERCHANT, banque.getTrackingId());

        return boutiqueRepository.findAll().stream()
                .filter(b -> b.getMerchant() != null && bankMerchantIds.contains(b.getMerchant().getTrackingId()))
                .map(b -> {
                    String proprietaireNom = b.getMerchant().getFirstName() + " " + b.getMerchant().getLastName();
                    String numeroCompte = compteBancaireRepository.findByProprietaireTrackingId(b.getMerchant().getTrackingId())
                            .map(cb -> cb.getAccountNumber())
                            .orElse("Non renseigné");

                    return BoutiqueLiquidationInfoResponse.builder()
                            .boutiqueTrackingId(b.getTrackingId())
                            .nomBoutique(b.getName())
                            .categorieShop("INCONNU")
                            .numeroCompte(numeroCompte)
                            .soldeWallet(b.getWallet() != null ? b.getWallet().getBalance() : BigDecimal.ZERO)
                            .proprietaireNom(proprietaireNom)
                            .merchantTrackingId(b.getMerchant().getTrackingId())
                            .walletTrackingId(b.getWallet() != null ? b.getWallet().getTrackingId() : null)
                            .walletStatus(b.getWallet() != null && b.getWallet().getStatus() != null ? b.getWallet().getStatus().name() : "ACTIF")
                            .build();
                }).collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<MerchantKycInfoResponse> getMerchants(UUID bankOperatorTrackingId) {
        log.info("Fetching merchants (KYC) for bank operator {}", bankOperatorTrackingId);
        Banque banque = resolveBankOrThrow(bankOperatorTrackingId);
        Set<UUID> bankMerchantIds = getOwnerIdsForBank(ProprietaireType.MERCHANT, banque.getTrackingId());

        return merchantRepository.findAll().stream()
                .filter(m -> bankMerchantIds.contains(m.getTrackingId()))
                .map(m -> {
                    String numeroCompte = compteBancaireRepository.findByProprietaireTrackingId(m.getTrackingId())
                            .map(cb -> cb.getAccountNumber())
                            .orElse("Non renseigné");

                    List<com.backend.gns.commerce.domain.models.Boutique> boutiques =
                            boutiqueRepository.findByMerchant(m);

                    java.util.Optional<com.backend.gns.commerce.domain.models.Boutique> boutiqueAvecWallet =
                            boutiques.stream()
                                    .filter(b -> b.getWallet() != null)
                                    .findFirst();

                    List<String> nomsBoutiques = boutiques.stream()
                            .map(com.backend.gns.commerce.domain.models.Boutique::getName)
                            .collect(Collectors.toList());

                    return MerchantKycInfoResponse.builder()
                            .merchantTrackingId(m.getTrackingId())
                            .nom(m.getLastName())
                            .prenom(m.getFirstName())
                            .email(m.getEmail())
                            .phoneNumber(m.getPhoneNumber())
                            .kycStatus(m.getKycStatus() != null ? m.getKycStatus().name() : "EN_ATTENTE")
                            .numeroCompte(numeroCompte)
                            .walletTrackingId(boutiqueAvecWallet.map(b -> b.getWallet().getTrackingId()).orElse(null))
                            .walletStatus(boutiqueAvecWallet.map(b -> b.getWallet().getStatus() != null ? b.getWallet().getStatus().name() : "ACTIF").orElse("ACTIF"))
                            .soldeWallet(boutiqueAvecWallet.map(b -> b.getWallet().getBalance()).orElse(BigDecimal.ZERO))
                            .nomsBoutiques(nomsBoutiques)
                            .nombreBoutiques(boutiques.size())
                            .build();
                }).collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<StudentDepenseResponse> getStudentDepenses(UUID studentTrackingId) {
        log.info("Fetching expenses for student {}", studentTrackingId);
        return transactionRepository.findBySenderTrackingId(studentTrackingId).stream()
                .filter(t -> t.getStatus() == TransactionStatut.VALIDE)
                .sorted(Comparator.comparing(Transaction::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .map(t -> {
                    BigDecimal montantDebite = t.getAmountDebited() != null ? t.getAmountDebited() : t.getAmount();
                    return StudentDepenseResponse.builder()
                            .trackingId(t.getTrackingId())
                            .date(t.getCreatedAt())
                            .montant(montantDebite)
                            .boutiqueNom(t.getReceiver() != null ? t.getReceiver().getName() : "Inconnu")
                            .montantAchat(t.getAmount())
                            .fraisService(t.getTotalCommission() != null ? t.getTotalCommission() : BigDecimal.ZERO)
                            .commissionBanque(t.getBankCommission() != null ? t.getBankCommission() : BigDecimal.ZERO)
                            .commissionGns(t.getGnsCommission() != null ? t.getGnsCommission() : BigDecimal.ZERO)
                            .montantDebite(montantDebite)
                            .statut(t.getStatus() != null ? t.getStatus().name() : "VALIDE")
                            .build();
                })
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<TransactionResponse> getTransactions(UUID bankOperatorTrackingId, UUID scolariteYearTrackingId) {
        log.info("Fetching bank transactions for operator {} and scolariteYear {}", bankOperatorTrackingId, scolariteYearTrackingId);
        Banque banque = resolveBankOrThrow(bankOperatorTrackingId);
        UUID bankTrackingId = banque.getTrackingId();
        Set<UUID> bankStudentIds = getOwnerIdsForBank(ProprietaireType.STUDENT, bankTrackingId);
        Set<UUID> bankMerchantIds = getOwnerIdsForBank(ProprietaireType.MERCHANT, bankTrackingId);

        LocalDateTime[] period = resolvePeriod(scolariteYearTrackingId);
        return transactionRepository.findByCreatedAtBetween(period[0], period[1]).stream()
                .filter(t -> t.getStatus() == TransactionStatut.VALIDE)
                .filter(t -> (t.getSender() != null && bankStudentIds.contains(t.getSender().getTrackingId()))
                        || (t.getReceiver() != null && t.getReceiver().getMerchant() != null
                        && bankMerchantIds.contains(t.getReceiver().getMerchant().getTrackingId())))
                .sorted(Comparator.comparing(Transaction::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .map(transactionMapper::toResponse)
                .toList();
    }
}

package com.backend.gns.commerce.domain.services.impl;

import com.backend.gns.commerce.application.dtos.responses.MerchantKycInfoResponse;
import com.backend.gns.commerce.application.dtos.responses.StudentLiquidationInfoResponse;
import com.backend.gns.commerce.domain.enums.TransactionStatut;
import com.backend.gns.commerce.domain.models.Boutique;
import com.backend.gns.commerce.domain.models.Merchant;
import com.backend.gns.commerce.domain.models.Transaction;
import com.backend.gns.commerce.infrastructure.repositories.BoutiqueRepository;
import com.backend.gns.commerce.infrastructure.repositories.MerchantRepository;
import com.backend.gns.commerce.infrastructure.repositories.TransactionRepository;
import com.backend.gns.core.parametrage.domain.enums.ProprietaireType;
import com.backend.gns.core.parametrage.domain.models.Banque;
import com.backend.gns.core.parametrage.domain.models.CompteBancaire;
import com.backend.gns.core.parametrage.infrastructure.repositories.CompteBancaireRepository;
import com.backend.gns.student.domain.models.Student;
import com.backend.gns.student.domain.services.ScolariteYearService;
import com.backend.gns.student.infrastructure.repositories.StudentRepository;
import com.backend.gns.user.application.dtos.responses.BankFinancialSummaryResponse;
import com.backend.gns.user.domain.models.AdminBanque;
import com.backend.gns.user.infrastructure.repositories.UserRepository;
import com.backend.gns.wallet.domain.enums.WalletStatus;
import com.backend.gns.wallet.domain.models.Wallet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BankPortalServiceImplTest {

    @Mock
    private TransactionRepository transactionRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private CompteBancaireRepository compteBancaireRepository;
    @Mock
    private StudentRepository studentRepository;
    @Mock
    private BoutiqueRepository boutiqueRepository;
    @Mock
    private MerchantRepository merchantRepository;
    @Mock
    private ScolariteYearService scolariteYearService;

    @InjectMocks
    private BankPortalServiceImpl bankPortalService;

    @Test
    void getFinancialSummary_balances1PercentAccountingAndIsolatesByBank() {
        UUID ecoOperatorId = UUID.randomUUID();
        UUID oraOperatorId = UUID.randomUUID();
        UUID ecoBankId = UUID.randomUUID();
        UUID oraBankId = UUID.randomUUID();

        Banque ecoBank = new Banque();
        ecoBank.setTrackingId(ecoBankId);
        ecoBank.setName("EcoBank");
        AdminBanque ecoAdmin = new AdminBanque();
        ecoAdmin.setTrackingId(ecoOperatorId);
        ecoAdmin.setBanque(ecoBank);

        Banque oraBank = new Banque();
        oraBank.setTrackingId(oraBankId);
        oraBank.setName("OraBank");
        AdminBanque oraAdmin = new AdminBanque();
        oraAdmin.setTrackingId(oraOperatorId);
        oraAdmin.setBanque(oraBank);

        UUID studentEcoId = UUID.randomUUID();
        Student studentEco = new Student();
        studentEco.setTrackingId(studentEcoId);

        UUID merchantEcoId = UUID.randomUUID();
        Merchant merchantEco = new Merchant();
        merchantEco.setTrackingId(merchantEcoId);
        Boutique boutiqueEco = new Boutique();
        boutiqueEco.setTrackingId(UUID.randomUUID());
        boutiqueEco.setMerchant(merchantEco);

        CompteBancaire studentEcoAcc = new CompteBancaire();
        studentEcoAcc.setBank(ecoBank);
        studentEcoAcc.setProprietaire(studentEco);
        CompteBancaire merchantEcoAcc = new CompteBancaire();
        merchantEcoAcc.setBank(ecoBank);
        merchantEcoAcc.setProprietaire(merchantEco);

        LocalDateTime now = LocalDateTime.now();
        Transaction tx1 = Transaction.builder()
                .trackingId(UUID.randomUUID())
                .sender(studentEco)
                .receiver(boutiqueEco)
                .amount(new BigDecimal("100.00"))
                .amountDebited(new BigDecimal("101.00"))
                .amountCredited(new BigDecimal("100.00"))
                .totalCommission(new BigDecimal("1.00"))
                .gnsCommission(new BigDecimal("0.60"))
                .bankCommission(new BigDecimal("0.40"))
                .retrievedByBoutique(false)
                .status(TransactionStatut.VALIDE)
                .createdAt(now)
                .build();
        Transaction tx2 = Transaction.builder()
                .trackingId(UUID.randomUUID())
                .sender(studentEco)
                .receiver(boutiqueEco)
                .amount(new BigDecimal("2000.00"))
                .amountDebited(new BigDecimal("2020.00"))
                .amountCredited(new BigDecimal("2000.00"))
                .totalCommission(new BigDecimal("20.00"))
                .gnsCommission(new BigDecimal("12.00"))
                .bankCommission(new BigDecimal("8.00"))
                .retrievedByBoutique(false)
                .status(TransactionStatut.VALIDE)
                .createdAt(now)
                .build();

        when(scolariteYearService.findActiveYear()).thenReturn(Optional.empty());
        when(userRepository.findByTrackingId(ecoOperatorId)).thenReturn(Optional.of(ecoAdmin));
        when(userRepository.findByTrackingId(oraOperatorId)).thenReturn(Optional.of(oraAdmin));
        when(compteBancaireRepository.findAllByOwnerTypeAndBank_TrackingId(ProprietaireType.STUDENT, ecoBankId))
                .thenReturn(List.of(studentEcoAcc));
        when(compteBancaireRepository.findAllByOwnerTypeAndBank_TrackingId(ProprietaireType.MERCHANT, ecoBankId))
                .thenReturn(List.of(merchantEcoAcc));
        when(compteBancaireRepository.findAllByOwnerTypeAndBank_TrackingId(ProprietaireType.STUDENT, oraBankId))
                .thenReturn(List.of());
        when(compteBancaireRepository.findAllByOwnerTypeAndBank_TrackingId(ProprietaireType.MERCHANT, oraBankId))
                .thenReturn(List.of());
        when(transactionRepository.findByCreatedAtBetween(any(), any())).thenReturn(List.of(tx1, tx2));

        BankFinancialSummaryResponse ecoSummary = bankPortalService.getFinancialSummary(ecoOperatorId, null);
        assertEquals(new BigDecimal("2121.00"), ecoSummary.getTotalDepensesAchats());
        assertEquals(new BigDecimal("2100.00"), ecoSummary.getTotalNetCommercants());
        assertEquals(new BigDecimal("12.60"), ecoSummary.getTotalCommissionsAchats());
        assertEquals(new BigDecimal("8.40"), ecoSummary.getTotalCommissionsBanque());

        BankFinancialSummaryResponse oraSummary = bankPortalService.getFinancialSummary(oraOperatorId, null);
        assertEquals(BigDecimal.ZERO, oraSummary.getTotalDepensesAchats());
        assertEquals(BigDecimal.ZERO, oraSummary.getTotalNetCommercants());
        assertEquals(BigDecimal.ZERO, oraSummary.getTotalCommissionsAchats());
        assertEquals(BigDecimal.ZERO, oraSummary.getTotalCommissionsBanque());
    }

    @Test
    void getStudentsAndMerchants_returnsOnlyUsersOwnedByOperatorBank() {
        UUID ecoOperatorId = UUID.randomUUID();
        UUID ecoBankId = UUID.randomUUID();

        Banque ecoBank = new Banque();
        ecoBank.setTrackingId(ecoBankId);
        ecoBank.setName("EcoBank");
        AdminBanque ecoAdmin = new AdminBanque();
        ecoAdmin.setTrackingId(ecoOperatorId);
        ecoAdmin.setBanque(ecoBank);

        Wallet wEco = new Wallet();
        wEco.setTrackingId(UUID.randomUUID());
        wEco.setBalance(new BigDecimal("33879.00"));
        wEco.setStatus(WalletStatus.ACTIF);

        Student studentEco = new Student();
        studentEco.setTrackingId(UUID.randomUUID());
        studentEco.setFirstName("Richard");
        studentEco.setLastName("WOROU");
        studentEco.setWallet(wEco);

        Student studentOra = new Student();
        studentOra.setTrackingId(UUID.randomUUID());
        studentOra.setFirstName("Kodjo");
        studentOra.setLastName("AMOUZOU");

        Merchant merchantEco = new Merchant();
        merchantEco.setTrackingId(UUID.randomUUID());
        merchantEco.setFirstName("Noel");
        merchantEco.setLastName("SAMA");

        Merchant merchantOra = new Merchant();
        merchantOra.setTrackingId(UUID.randomUUID());
        merchantOra.setFirstName("Autre");
        merchantOra.setLastName("BANQUE");

        CompteBancaire studentEcoAcc = new CompteBancaire();
        studentEcoAcc.setBank(ecoBank);
        studentEcoAcc.setProprietaire(studentEco);
        studentEcoAcc.setAccountNumber("ECO-ST-1");

        CompteBancaire merchantEcoAcc = new CompteBancaire();
        merchantEcoAcc.setBank(ecoBank);
        merchantEcoAcc.setProprietaire(merchantEco);
        merchantEcoAcc.setAccountNumber("ECO-MC-1");

        when(userRepository.findByTrackingId(ecoOperatorId)).thenReturn(Optional.of(ecoAdmin));
        when(compteBancaireRepository.findAllByOwnerTypeAndBank_TrackingId(ProprietaireType.STUDENT, ecoBankId))
                .thenReturn(List.of(studentEcoAcc));
        when(compteBancaireRepository.findAllByOwnerTypeAndBank_TrackingId(ProprietaireType.MERCHANT, ecoBankId))
                .thenReturn(List.of(merchantEcoAcc));
        when(studentRepository.findAll()).thenReturn(List.of(studentEco, studentOra));
        when(merchantRepository.findAll()).thenReturn(List.of(merchantEco, merchantOra));
        when(compteBancaireRepository.findByProprietaireTrackingId(studentEco.getTrackingId())).thenReturn(Optional.of(studentEcoAcc));
        when(compteBancaireRepository.findByProprietaireTrackingId(merchantEco.getTrackingId())).thenReturn(Optional.of(merchantEcoAcc));
        when(transactionRepository.findBySenderTrackingId(studentEco.getTrackingId())).thenReturn(List.of());
        when(boutiqueRepository.findByMerchant(merchantEco)).thenReturn(List.of());

        List<StudentLiquidationInfoResponse> students = bankPortalService.getStudents(ecoOperatorId);
        assertEquals(1, students.size());
        assertEquals(studentEco.getTrackingId(), students.get(0).getStudentTrackingId());
        assertEquals("ECO-ST-1", students.get(0).getNumeroCompte());

        List<MerchantKycInfoResponse> merchants = bankPortalService.getMerchants(ecoOperatorId);
        assertEquals(1, merchants.size());
        assertEquals(merchantEco.getTrackingId(), merchants.get(0).getMerchantTrackingId());
        assertEquals("ECO-MC-1", merchants.get(0).getNumeroCompte());
    }
}

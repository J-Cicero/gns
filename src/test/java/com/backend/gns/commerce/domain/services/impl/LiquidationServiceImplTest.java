package com.backend.gns.commerce.domain.services.impl;

import com.backend.gns.commerce.application.dtos.requests.LiquidationRequest;
import com.backend.gns.commerce.application.dtos.responses.LiquidationResponse;
import com.backend.gns.commerce.application.mappers.LiquidationMapper;
import com.backend.gns.commerce.domain.enums.LiquidationStatut;
import com.backend.gns.commerce.domain.enums.TransactionStatut;
import com.backend.gns.commerce.domain.models.Boutique;
import com.backend.gns.commerce.domain.models.Liquidation;
import com.backend.gns.commerce.domain.models.Transaction;
import com.backend.gns.commerce.infrastructure.repositories.BoutiqueRepository;
import com.backend.gns.commerce.infrastructure.repositories.LiquidationRepository;
import com.backend.gns.commerce.infrastructure.repositories.TransactionRepository;
import com.backend.gns.core.notification.domain.services.NotificationService;
import com.backend.gns.core.parametrage.domain.models.Banque;
import com.backend.gns.student.domain.models.ScolariteYear;
import com.backend.gns.student.infrastructure.repositories.ScolariteYearRepository;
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

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LiquidationServiceImplTest {

    @Mock
    private LiquidationRepository liquidationRepository;
    @Mock
    private LiquidationMapper liquidationMapper;
    @Mock
    private BoutiqueRepository boutiqueRepository;
    @Mock
    private TransactionRepository transactionRepository;
    @Mock
    private ScolariteYearRepository scolariteYearRepository;
    @Mock
    private NotificationService notificationService;
    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private LiquidationServiceImpl liquidationService;

    @Test
    void create_withSelectedTransactionIds_attachesOnlySelectedAndComputesExactSum() {
        UUID boutiqueId = UUID.randomUUID();
        Wallet wallet = new Wallet();
        wallet.setStatus(WalletStatus.ACTIF);

        Boutique boutique = new Boutique();
        boutique.setTrackingId(boutiqueId);
        boutique.setName("Boutique Test");
        boutique.setWallet(wallet);

        UUID tx1Id = UUID.randomUUID();
        UUID tx2Id = UUID.randomUUID();
        UUID tx3Id = UUID.randomUUID();

        Transaction tx1 = Transaction.builder()
                .trackingId(tx1Id)
                .amount(new BigDecimal("1000"))
                .amountCredited(new BigDecimal("980"))
                .status(TransactionStatut.VALIDE)
                .build();
        Transaction tx2 = Transaction.builder()
                .trackingId(tx2Id)
                .amount(new BigDecimal("2000"))
                .amountCredited(new BigDecimal("1960"))
                .status(TransactionStatut.VALIDE)
                .build();
        Transaction tx3 = Transaction.builder()
                .trackingId(tx3Id)
                .amount(new BigDecimal("500"))
                .amountCredited(new BigDecimal("490"))
                .status(TransactionStatut.VALIDE)
                .build();

        ScolariteYear year = new ScolariteYear();

        when(boutiqueRepository.findByTrackingId(boutiqueId)).thenReturn(Optional.of(boutique));
        when(transactionRepository.findByReceiverTrackingIdAndStatusAndLiquidationIsNull(boutiqueId, TransactionStatut.VALIDE))
                .thenReturn(List.of(tx1, tx2, tx3));
        when(scolariteYearRepository.findByIsOpenTrue()).thenReturn(Optional.of(year));
        when(liquidationRepository.save(any(Liquidation.class))).thenAnswer(inv -> inv.getArgument(0));
        when(liquidationMapper.toResponse(any(Liquidation.class))).thenAnswer(inv -> {
            Liquidation l = inv.getArgument(0);
            return new LiquidationResponse(l.getTrackingId(), boutiqueId, "Boutique Test", "Merchant", "ACC-1",
                    l.getAmountToLiquidate(), l.getCreatedAt(), null, l.getStatus(), null, null);
        });

        LiquidationRequest request = new LiquidationRequest(boutiqueId, new BigDecimal("2940"), List.of(tx1Id, tx2Id));
        LiquidationResponse response = liquidationService.create(request);

        assertEquals(new BigDecimal("2940"), response.amountToLiquidate());
        assertNotNull(tx1.getLiquidation());
        assertNotNull(tx2.getLiquidation());
        assertNull(tx3.getLiquidation());
        verify(transactionRepository).saveAll(List.of(tx1, tx2));
    }

    @Test
    void create_withUnavailableTransactionId_throwsRuntimeException() {
        UUID boutiqueId = UUID.randomUUID();
        Wallet wallet = new Wallet();
        wallet.setStatus(WalletStatus.ACTIF);

        Boutique boutique = new Boutique();
        boutique.setTrackingId(boutiqueId);
        boutique.setWallet(wallet);

        UUID tx1Id = UUID.randomUUID();
        UUID missingTxId = UUID.randomUUID();

        Transaction tx1 = Transaction.builder()
                .trackingId(tx1Id)
                .amount(new BigDecimal("1000"))
                .amountCredited(new BigDecimal("980"))
                .status(TransactionStatut.VALIDE)
                .build();

        when(boutiqueRepository.findByTrackingId(boutiqueId)).thenReturn(Optional.of(boutique));
        when(transactionRepository.findByReceiverTrackingIdAndStatusAndLiquidationIsNull(boutiqueId, TransactionStatut.VALIDE))
                .thenReturn(List.of(tx1));

        LiquidationRequest request = new LiquidationRequest(boutiqueId, new BigDecimal("1980"), List.of(tx1Id, missingTxId));
        assertThrows(RuntimeException.class, () -> liquidationService.create(request));
        verify(liquidationRepository, never()).save(any());
    }

    @Test
    void findAll_withBankOperator_filtersStrictlyByOperatorBankAndSortsNewestFirst() {
        UUID operatorId = UUID.randomUUID();
        UUID bankAId = UUID.randomUUID();
        UUID bankBId = UUID.randomUUID();

        Banque bankA = new Banque();
        bankA.setTrackingId(bankAId);
        bankA.setName("Banque A");
        AdminBanque admin = new AdminBanque();
        admin.setTrackingId(operatorId);
        admin.setBanque(bankA);

        LocalDateTime t1 = LocalDateTime.now().minusHours(3);
        LocalDateTime t2 = LocalDateTime.now().minusHours(2);
        LocalDateTime t3 = LocalDateTime.now().minusHours(1);
        LocalDateTime t4 = LocalDateTime.now();

        Liquidation liqOldA = Liquidation.builder().trackingId(UUID.randomUUID()).createdAt(t1).status(LiquidationStatut.EN_ATTENTE).amountToLiquidate(BigDecimal.TEN).build();
        Liquidation liqOtherB = Liquidation.builder().trackingId(UUID.randomUUID()).createdAt(t2).status(LiquidationStatut.EN_ATTENTE).amountToLiquidate(BigDecimal.TEN).build();
        Liquidation liqNoBank = Liquidation.builder().trackingId(UUID.randomUUID()).createdAt(t3).status(LiquidationStatut.EN_ATTENTE).amountToLiquidate(BigDecimal.TEN).build();
        Liquidation liqNewA = Liquidation.builder().trackingId(UUID.randomUUID()).createdAt(t4).status(LiquidationStatut.EN_ATTENTE).amountToLiquidate(BigDecimal.TEN).build();

        when(userRepository.findByTrackingId(operatorId)).thenReturn(Optional.of(admin));
        when(liquidationRepository.findAll()).thenReturn(List.of(liqOldA, liqOtherB, liqNoBank, liqNewA));
        when(liquidationMapper.toResponse(liqOldA)).thenReturn(new LiquidationResponse(liqOldA.getTrackingId(), UUID.randomUUID(), "B1", "M1", "A1", BigDecimal.TEN, t1, null, LiquidationStatut.EN_ATTENTE, bankAId, "Banque A"));
        when(liquidationMapper.toResponse(liqOtherB)).thenReturn(new LiquidationResponse(liqOtherB.getTrackingId(), UUID.randomUUID(), "B2", "M2", "A2", BigDecimal.TEN, t2, null, LiquidationStatut.EN_ATTENTE, bankBId, "Banque B"));
        when(liquidationMapper.toResponse(liqNoBank)).thenReturn(new LiquidationResponse(liqNoBank.getTrackingId(), UUID.randomUUID(), "B3", "M3", "A3", BigDecimal.TEN, t3, null, LiquidationStatut.EN_ATTENTE, null, null));
        when(liquidationMapper.toResponse(liqNewA)).thenReturn(new LiquidationResponse(liqNewA.getTrackingId(), UUID.randomUUID(), "B4", "M4", "A4", BigDecimal.TEN, t4, null, LiquidationStatut.EN_ATTENTE, bankAId, "Banque A"));

        List<LiquidationResponse> result = liquidationService.findAll(operatorId);

        assertEquals(2, result.size());
        assertEquals(liqNewA.getTrackingId(), result.get(0).trackingId());
        assertEquals(liqOldA.getTrackingId(), result.get(1).trackingId());
    }
}

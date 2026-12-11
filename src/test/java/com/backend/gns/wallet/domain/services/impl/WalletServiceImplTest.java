package com.backend.gns.wallet.domain.services.impl;

import com.backend.gns.core.parametrage.domain.enums.TypeParametreGns;
import com.backend.gns.core.parametrage.domain.models.ParametreGns;
import com.backend.gns.core.parametrage.infrastructure.repositories.ParametreGnsRepository;
import com.backend.gns.wallet.application.mappers.WalletMapper;
import com.backend.gns.wallet.domain.enums.WalletStatus;
import com.backend.gns.wallet.domain.enums.WalletType;
import com.backend.gns.wallet.domain.models.Wallet;
import com.backend.gns.wallet.infrastructure.repositories.VersementRepository;
import com.backend.gns.wallet.infrastructure.repositories.WalletRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WalletServiceImplTest {

    @Mock
    private WalletRepository walletRepository;
    @Mock
    private WalletMapper walletMapper;
    @Mock
    private VersementRepository versementRepository;
    @Mock
    private ParametreGnsRepository parametreGnsRepository;

    @InjectMocks
    private WalletServiceImpl walletService;

    private Wallet buildWallet(UUID id, WalletType type, WalletStatus status, String balance, String limit) {
        Wallet wallet = new Wallet();
        wallet.setTrackingId(id);
        wallet.setWalletType(type);
        wallet.setStatus(status);
        wallet.setBalance(new BigDecimal(balance));
        wallet.setLimitAmount(new BigDecimal(limit));
        return wallet;
    }

    private ParametreGns buildParam(TypeParametreGns type, String value) {
        ParametreGns param = new ParametreGns();
        param.setNomParametre(type);
        param.setValeurParametre(value);
        param.setValeurAsBigDecimal(new BigDecimal(value));
        return param;
    }

    @Test
    void crediter_acceptsStudentWalletWithinMajorationCeiling() {
        UUID walletId = UUID.randomUUID();
        Wallet wallet = buildWallet(walletId, WalletType.STUDENT, WalletStatus.INACTIF, "18000", "54000");
        ParametreGns ceiling = buildParam(TypeParametreGns.MONTANT_BOURSE_MAJORATION, "54000");

        when(walletRepository.findByTrackingIdWithLock(walletId)).thenReturn(Optional.of(wallet));
        when(parametreGnsRepository.findByNomParametre(TypeParametreGns.MONTANT_BOURSE_MAJORATION))
                .thenReturn(Optional.of(ceiling));
        when(walletRepository.saveAndFlush(any(Wallet.class))).thenAnswer(inv -> inv.getArgument(0));

        walletService.crediter(walletId, new BigDecimal("36000"));

        assertEquals(new BigDecimal("54000"), wallet.getBalance());
        assertEquals(new BigDecimal("54000"), wallet.getLimitAmount());
        assertEquals(WalletStatus.ACTIF, wallet.getStatus());
        verify(walletRepository).saveAndFlush(wallet);
    }

    @Test
    void crediter_rejectsStudentWalletAboveMajorationCeiling() {
        UUID walletId = UUID.randomUUID();
        Wallet wallet = buildWallet(walletId, WalletType.STUDENT, WalletStatus.ACTIF, "36000", "144000");
        ParametreGns ceiling = buildParam(TypeParametreGns.MONTANT_BOURSE_MAJORATION, "54000");

        when(walletRepository.findByTrackingIdWithLock(walletId)).thenReturn(Optional.of(wallet));
        when(parametreGnsRepository.findByNomParametre(TypeParametreGns.MONTANT_BOURSE_MAJORATION))
                .thenReturn(Optional.of(ceiling));

        assertThrows(IllegalStateException.class,
                () -> walletService.crediter(walletId, new BigDecimal("20000")));

        assertEquals(new BigDecimal("36000"), wallet.getBalance());
        verify(walletRepository, never()).saveAndFlush(any());
    }

    @Test
    void crediter_acceptsBoutiqueWalletWithinMajorationCeiling() {
        UUID walletId = UUID.randomUUID();
        Wallet wallet = buildWallet(walletId, WalletType.BOUTIQUE, WalletStatus.ACTIF, "40000", "50000");
        ParametreGns ceiling = buildParam(TypeParametreGns.MAJORATION_MONTANT_BOUTIQUE, "100000");

        when(walletRepository.findByTrackingIdWithLock(walletId)).thenReturn(Optional.of(wallet));
        when(parametreGnsRepository.findByNomParametre(TypeParametreGns.MAJORATION_MONTANT_BOUTIQUE))
                .thenReturn(Optional.of(ceiling));
        when(walletRepository.saveAndFlush(any(Wallet.class))).thenAnswer(inv -> inv.getArgument(0));

        walletService.crediter(walletId, new BigDecimal("60000"));

        assertEquals(new BigDecimal("100000"), wallet.getBalance());
        assertEquals(new BigDecimal("100000"), wallet.getLimitAmount());
        verify(walletRepository).saveAndFlush(wallet);
    }

    @Test
    void crediter_rejectsBoutiqueWalletAboveMajorationCeiling() {
        UUID walletId = UUID.randomUUID();
        Wallet wallet = buildWallet(walletId, WalletType.BOUTIQUE, WalletStatus.ACTIF, "70000", "100000");
        ParametreGns ceiling = buildParam(TypeParametreGns.MAJORATION_MONTANT_BOUTIQUE, "100000");

        when(walletRepository.findByTrackingIdWithLock(walletId)).thenReturn(Optional.of(wallet));
        when(parametreGnsRepository.findByNomParametre(TypeParametreGns.MAJORATION_MONTANT_BOUTIQUE))
                .thenReturn(Optional.of(ceiling));

        assertThrows(IllegalStateException.class,
                () -> walletService.crediter(walletId, new BigDecimal("40000")));

        assertEquals(new BigDecimal("70000"), wallet.getBalance());
        verify(walletRepository, never()).saveAndFlush(any());
    }
}

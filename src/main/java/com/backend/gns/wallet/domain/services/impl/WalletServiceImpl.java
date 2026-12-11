package com.backend.gns.wallet.domain.services.impl;

import com.backend.gns.core.parametrage.domain.enums.TypeParametreGns;
import com.backend.gns.core.parametrage.domain.models.ParametreGns;
import com.backend.gns.core.parametrage.infrastructure.repositories.ParametreGnsRepository;
import com.backend.gns.wallet.application.dtos.requests.WalletRequest;
import com.backend.gns.wallet.application.dtos.responses.WalletResponse;
import com.backend.gns.wallet.application.mappers.WalletMapper;
import com.backend.gns.wallet.domain.enums.WalletFundingLevel;
import com.backend.gns.wallet.domain.enums.WalletStatus;
import com.backend.gns.wallet.domain.enums.WalletType;
import com.backend.gns.wallet.domain.models.Wallet;
import com.backend.gns.wallet.domain.services.WalletService;
import com.backend.gns.wallet.infrastructure.repositories.VersementRepository;
import com.backend.gns.wallet.infrastructure.repositories.WalletRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class WalletServiceImpl implements WalletService {

  private final WalletRepository walletRepository;
  private final WalletMapper walletMapper;
  private final VersementRepository versementRepository;
  private final ParametreGnsRepository parametreGnsRepository;
  
  private static final int DEFAULT_PAGE_SIZE = 10;

  private Pageable normalize(Pageable pageable) {
    int size = pageable.getPageSize() > 0 ? pageable.getPageSize() : DEFAULT_PAGE_SIZE;
    return PageRequest.of(pageable.getPageNumber(), size, pageable.getSort());
  }

  private Wallet findWalletOrThrow(UUID trackingId) {
    return walletRepository
        .findByTrackingId(trackingId)
        .orElseThrow(
            () -> {
              log.warn("Portefeuille introuvable avec trackingId: {}", trackingId);
              return new com.backend.gns.user.domain.exception.ResourceNotFoundException(
                  "Portefeuille non trouvé avec l'ID: " + trackingId);
            });
  }

  private Wallet findWalletWithLockOrThrow(UUID trackingId) {
    return walletRepository
        .findByTrackingIdWithLock(trackingId)
        .orElseThrow(
            () -> {
              log.warn("Portefeuille introuvable avec trackingId: {}", trackingId);
              return new com.backend.gns.user.domain.exception.ResourceNotFoundException(
                  "Portefeuille non trouvé avec l'ID: " + trackingId);
            });
  }

  private BigDecimal resolveWalletCeiling(WalletType walletType) {
    TypeParametreGns paramType;
    BigDecimal fallback;
    if (walletType == WalletType.STUDENT) {
      paramType = TypeParametreGns.MONTANT_BOURSE_MAJORATION;
      fallback = new BigDecimal("54000");
    } else if (walletType == WalletType.BOUTIQUE) {
      paramType = TypeParametreGns.MAJORATION_MONTANT_BOUTIQUE;
      fallback = new BigDecimal("100000");
    } else {
      return new BigDecimal("100000");
    }

    return parametreGnsRepository.findByNomParametre(paramType)
        .map(param -> {
          if (param.getValeurAsBigDecimal() != null && param.getValeurAsBigDecimal().compareTo(BigDecimal.ZERO) > 0) {
            return param.getValeurAsBigDecimal();
          }
          if (param.getValeurParametre() != null && !param.getValeurParametre().isBlank()) {
            try {
              BigDecimal parsed = new BigDecimal(param.getValeurParametre().trim());
              if (parsed.compareTo(BigDecimal.ZERO) > 0) {
                return parsed;
              }
            } catch (NumberFormatException ignored) {
            }
          }
          return fallback;
        })
        .orElse(fallback);
  }

  private void updateWalletBalance(Wallet wallet, BigDecimal amount, boolean isCredit) {
    if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
      throw new IllegalArgumentException("Le montant doit être strictement positif.");
    }
    
    if (isCredit) {
      ensureWalletCanReceiveFunds(wallet);
      BigDecimal maxCeiling = resolveWalletCeiling(wallet.getWalletType());
      wallet.setLimitAmount(maxCeiling);
      BigDecimal newBalance = wallet.getBalance().add(amount);
      if (newBalance.compareTo(maxCeiling) > 0) {
        throw new IllegalStateException("Crédit refusé : le nouveau solde (" + newBalance + " FCFA) dépasserait le plafond maximal autorisé du wallet (" + maxCeiling + " FCFA).");
      }
      wallet.setBalance(newBalance);
      if (wallet.getStatus() == WalletStatus.INACTIF && wallet.getBalance().compareTo(BigDecimal.ZERO) > 0) {
          wallet.setStatus(WalletStatus.ACTIF);
      }
    } else {
      ensureWalletCanSpend(wallet);
      if (wallet.getBalance().compareTo(amount) < 0) {
        throw new IllegalStateException("Solde insuffisant.");
      }
      wallet.setBalance(wallet.getBalance().subtract(amount));
    }
    walletRepository.saveAndFlush(wallet);
    log.info("Portefeuille {} mis à jour. Nouveau solde: {}", wallet.getTrackingId(), wallet.getBalance());
  }

  private void ensureWalletCanReceiveFunds(Wallet wallet) {
    if (wallet.getStatus() == WalletStatus.GELE
        || wallet.getStatus() == WalletStatus.BLOQUE) {
      throw new IllegalStateException(
          "Crédit refusé : le wallet est gelé ou bloqué (" + wallet.getStatus() + ")");
    }
  }

  private void ensureWalletCanSpend(Wallet wallet) {
    if (wallet.getStatus() != WalletStatus.ACTIF) {
      throw new IllegalStateException(
          "Débit refusé : le wallet doit être actif (statut actuel: "
              + wallet.getStatus()
              + ")");
    }
  }

  @Override
  @Transactional
  public WalletResponse create(WalletRequest request) {
    log.info("Création d'un portefeuille de type: {}", request.walletType());

    Wallet wallet = walletMapper.toEntity(request);
    Wallet savedWallet = walletRepository.save(wallet);

    log.info("Portefeuille créé avec succès, trackingId: {}", savedWallet.getTrackingId());
    return walletMapper.toResponse(savedWallet);
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<WalletResponse> findByTrackingId(UUID trackingId) {
    log.debug("Recherche portefeuille par trackingId: {}", trackingId);
    return walletRepository.findByTrackingId(trackingId).map(walletMapper::toResponse);
  }

  @Override
  @Transactional
  public WalletResponse update(UUID trackingId, WalletRequest request) {
    log.info("Mise à jour portefeuille trackingId: {}", trackingId);

    Wallet wallet = findWalletOrThrow(trackingId);

    if (request.walletType() != null) wallet.setWalletType(request.walletType());
    if (request.status() != null) wallet.setStatus(request.status());
    if (request.balance() != null) wallet.setBalance(request.balance());

    Wallet updated = walletRepository.save(wallet);
    log.info("Portefeuille mis à jour avec succès, trackingId: {}", trackingId);
    return walletMapper.toResponse(updated);
  }

  @Override
  @Transactional
  public void delete(UUID trackingId) {
    log.info("Suppression portefeuille trackingId: {}", trackingId);
    Wallet wallet = findWalletOrThrow(trackingId);
    walletRepository.delete(wallet);
    log.info("Portefeuille supprimé avec succès, trackingId: {}", trackingId);
  }

  @Override
  @Transactional(readOnly = true)
  public Page<WalletResponse> findByTypeWallet(WalletType walletType, Pageable pageable) {
    log.debug("Recherche portefeuilles par type: {}", walletType);
    return walletRepository
        .findByWalletType(walletType, normalize(pageable))
        .map(walletMapper::toResponse);
  }

  @Override
  @Transactional(readOnly = true)
  public Page<WalletResponse> findFiltered(
      WalletType walletType,
      com.backend.gns.wallet.domain.enums.WalletFundingLevel fundingLevel,
      Pageable pageable) {
    log.debug("Recherche portefeuilles filtres: type={}, niveau={}", walletType, fundingLevel);
    return walletRepository
        .findFiltered(walletType, fundingLevel, normalize(pageable))
        .map(walletMapper::toResponse);
  }

  @Override
  @Transactional(readOnly = true)
  public Page<WalletResponse> findByStatutWallet(WalletStatus status, Pageable pageable) {
    log.debug("Recherche portefeuilles par statut: {}", status);
    return walletRepository
        .findByStatus(status, normalize(pageable))
        .map(walletMapper::toResponse);
  }

  @Override
  @Transactional(readOnly = true)
  public Page<WalletResponse> findByNiveauSolde(
          WalletFundingLevel fundingLevel, Pageable pageable) {
    log.debug("Recherche portefeuilles par niveau: {}", fundingLevel);
    return walletRepository
        .findByFundingLevel(fundingLevel, normalize(pageable))
        .map(walletMapper::toResponse);
  }

  @Override
  @Transactional(readOnly = true)
  public Page<WalletResponse> findBySoldeLessThan(BigDecimal amount, Pageable pageable) {
    log.debug("Recherche portefeuilles avec solde < {}", amount);
    return walletRepository
        .findByBalanceLessThan(amount, normalize(pageable))
        .map(walletMapper::toResponse);
  }

  @Override
  @Transactional(readOnly = true)
  public Page<WalletResponse> findBySoldeGreaterThan(BigDecimal amount, Pageable pageable) {
    log.debug("Recherche portefeuilles avec solde > {}", amount);
    return walletRepository
        .findByBalanceGreaterThan(amount, normalize(pageable))
        .map(walletMapper::toResponse);
  }

  @Override
  @Transactional(readOnly = true)
  public Page<WalletResponse> findAll(Pageable pageable) {
    log.debug("Récupération de tous les portefeuilles, page: {}", pageable.getPageNumber());
    return walletRepository.findAll(normalize(pageable)).map(walletMapper::toResponse);
  }

  @Transactional
  @Override
  public void crediter(UUID walletTrackingId, BigDecimal montant) {
    updateWalletBalance(findWalletWithLockOrThrow(walletTrackingId), montant, true);
  }

  @Transactional
  @Override
  public void debiter(UUID walletTrackingId, BigDecimal montant) {
    updateWalletBalance(findWalletWithLockOrThrow(walletTrackingId), montant, false);
  }

  @Override
  public boolean hasSufficientBalance(UUID walletTrackingId, BigDecimal amount) {
    Wallet wallet = findWalletOrThrow(walletTrackingId);
    return wallet.getBalance().compareTo(amount) >= 0;
  }

  @Override
  @Transactional
  public void remettreAZero(UUID walletTrackingId) {
    log.info("Remise à zéro du portefeuille trackingId: {}", walletTrackingId);
    Wallet wallet = findWalletOrThrow(walletTrackingId);

    BigDecimal balanceAtResest = wallet.getBalance();
    if (balanceAtResest.compareTo(BigDecimal.ZERO) == 0) {
      log.info("Le portefeuille est déjà à 0.");
      return;
    }

    wallet.setBalance(BigDecimal.ZERO);
    walletRepository.saveAndFlush(wallet);

    log.info("Portefeuille réinitialisé avec succès.");
  }

  @Transactional
  @Override
  public void remettreAZeroGroupe(List<UUID> walletTrackingIds) {
    log.info("Remise à zéro en masse de {} portefeuilles", walletTrackingIds.size());
    for (UUID id : walletTrackingIds) {
      try {
        remettreAZero(id);
      } catch (Exception e) {
        log.error("Échec de la remise à zéro pour le portefeuille {}: {}", id, e.getMessage());
      }
    }
  }

  @Override
  @Transactional
  public void gelerTousLesWalletsEtudiant(boolean geler) {
    WalletStatus targetStatus = geler ? WalletStatus.GELE : WalletStatus.ACTIF;
    walletRepository.updateStatutByType(targetStatus, WalletType.STUDENT);
    log.info("Tous les portefeuilles étudiants ont été mis à jour avec le statut: {}", targetStatus);
  }

  @Override
  @Transactional
  public void gelerWallet(UUID walletTrackingId, boolean geler) {
    Wallet wallet = findWalletOrThrow(walletTrackingId);
    WalletStatus targetStatus = geler ? WalletStatus.GELE : WalletStatus.ACTIF;
    wallet.setStatus(targetStatus);
    walletRepository.saveAndFlush(wallet);
    log.info("Portefeuille {} mis à jour avec le statut: {}", walletTrackingId, targetStatus);
  }

  @Override
  @Transactional
  public void gelerWalletsEnMasse(List<UUID> walletTrackingIds, boolean geler) {
    if (walletTrackingIds == null || walletTrackingIds.isEmpty()) return;
    WalletStatus targetStatus = geler ? WalletStatus.GELE : WalletStatus.ACTIF;
    log.info("Gel/Dégel en masse de {} portefeuilles vers le statut: {}", walletTrackingIds.size(), targetStatus);
    for (UUID id : walletTrackingIds) {
      try {
        gelerWallet(id, geler);
      } catch (Exception e) {
        log.error("Échec de la mise à jour du statut pour le portefeuille {}: {}", id, e.getMessage());
      }
    }
  }
}

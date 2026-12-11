package com.backend.gns.core.parametrage.infrastructure.init;

import com.backend.gns.core.parametrage.domain.enums.TypeParametreGns;
import com.backend.gns.core.parametrage.domain.models.ParametreGns;
import com.backend.gns.core.parametrage.infrastructure.repositories.ParametreGnsRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.UUID;

@Component
@RequiredArgsConstructor
@Slf4j
public class ParametresDataInitializer implements CommandLineRunner {

    private final ParametreGnsRepository repository;

    @Override
    public void run(String... args) {
        initParam(
                TypeParametreGns.MONTANT_BOURSE_BASE,
                "36000",
                new BigDecimal("36000"),
                36000,
                "Montant de base prévisionnel d'une tranche de bourse étudiante (en FCFA)."
        );

        initParam(
                TypeParametreGns.MONTANT_BOURSE_MAJORATION,
                "54000",
                new BigDecimal("54000"),
                54000,
                "Plafond maximal autorisé sur le wallet d'un étudiant (en FCFA). Le solde du portefeuille étudiant ne peut jamais dépasser ce montant."
        );

        initParam(
                TypeParametreGns.TAUX_COMMISSION_PAIEMENT,
                "0.01",
                new BigDecimal("0.01"),
                null,
                "Taux de commission prélevé sur chaque transaction StudCash (ex: 0.01 pour 1%)."
        );

        initParam(
                TypeParametreGns.PART_COMMISSION_GNS,
                "0.60",
                new BigDecimal("0.60"),
                null,
                "Part de la commission revenant à GNS (ex: 0.60 pour 60%, le solde de 40% revient à la banque partenaire)."
        );

        initParam(
                TypeParametreGns.FRAIS_CREATION_CARTE,
                "2000",
                new BigDecimal("2000"),
                2000,
                "Frais d'émission d'une carte physique NFC / QR Code StudCash (en FCFA)."
        );

        initParam(
                TypeParametreGns.MAJORATION_MONTANT_BOUTIQUE,
                "100000",
                new BigDecimal("100000"),
                100000,
                "Plafond maximal autorisé sur le wallet d'une boutique (en FCFA). Aucun versement ou recharge ne peut faire dépasser ce montant."
        );
    }

    private void initParam(
            TypeParametreGns type,
            String valeur,
            BigDecimal valeurBigDecimal,
            Integer valeurInteger,
            String description
    ) {
        if (repository.findByNomParametre(type).isEmpty()) {
            ParametreGns param = new ParametreGns();
            param.setTrackingId(UUID.randomUUID());
            param.setNomParametre(type);
            param.setValeurParametre(valeur);
            param.setValeurAsBigDecimal(valeurBigDecimal);
            param.setValeurAsInteger(valeurInteger);
            param.setDescription(description);
            repository.save(param);
            log.info("Paramètre système GNS initialisé : {} = {}", type, valeur);
        }
    }
}


package com.backend.gns.user.infrastructure.init;

import com.backend.gns.core.parametrage.domain.enums.KycStatus;
import com.backend.gns.user.domain.enums.UserRole;
import com.backend.gns.user.domain.models.User;
import com.backend.gns.user.infrastructure.repositories.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
@Slf4j
public class AdminDataInitializer implements CommandLineRunner {

  private final UserRepository userRepository;
  private final PasswordEncoder passwordEncoder;

  @Value("${app.admin.email:}")
  private String adminEmail;

  @Value("${app.admin.password:}")
  private String adminPassword;

  @Override
  public void run(String... args) {
    if (userRepository.existsByRole(UserRole.ADMIN_GNS)) {
      return;
    }

    if (adminEmail == null || adminEmail.isBlank() || adminPassword == null || adminPassword.isBlank()) {
      log.warn("Aucun ADMIN_GNS existant et GNS_ADMIN_EMAIL / GNS_ADMIN_PASSWORD non définis — initialisation ignorée.");
      return;
    }

    String normalizedEmail = adminEmail.trim();
    if (userRepository.findByEmail(normalizedEmail).isPresent()) {
      log.warn("Un utilisateur existe déjà avec l'email {} — impossible de créer l'ADMIN_GNS initial.", normalizedEmail);
      return;
    }

    User admin = new User();
    admin.setTrackingId(UUID.randomUUID());
    admin.setFirstName("Admin");
    admin.setLastName("GNS");
    admin.setEmail(normalizedEmail);
    admin.setPassword(passwordEncoder.encode(adminPassword));
    admin.setRole(UserRole.ADMIN_GNS);
    admin.setActive(true);
    admin.setKycStatus(KycStatus.VALIDE);

    userRepository.save(admin);
    log.info("Premier administrateur GNS créé avec succès pour l'email: {}", normalizedEmail);
  }
}

package com.stackup.assessment_service.user.bootstrap;

import com.stackup.assessment_service.auth.config.AuthProperties;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import com.stackup.assessment_service.user.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;

@Component
public class AdminBootstrapRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrapRunner.class);

    private final AuthProperties authProperties;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public AdminBootstrapRunner(
            AuthProperties authProperties,
            UserRepository userRepository,
            PasswordEncoder passwordEncoder) {
        this.authProperties = authProperties;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        AuthProperties.BootstrapAdmin adminConfig = authProperties.bootstrapAdmin();
        if (adminConfig == null || !adminConfig.isConfigured()) {
            return;
        }

        String normalizedEmail = adminConfig.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByRole(Role.ADMIN) || userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            return;
        }

        User admin = new User();
        admin.setEmail(normalizedEmail);
        admin.setPasswordHash(passwordEncoder.encode(adminConfig.password()));
        admin.setFullName(
                adminConfig.fullName() != null && !adminConfig.fullName().isBlank()
                        ? adminConfig.fullName().trim()
                        : "Platform Admin");
        admin.setRole(Role.ADMIN);
        admin.setEnabled(true);
        admin.setEmailVerified(true);
        admin.setEmailVerifiedAt(Instant.now());
        admin.setMustChangePassword(true);

        try {
            userRepository.saveAndFlush(admin);
            log.info("Bootstrapped initial ADMIN user: {}", normalizedEmail);
        } catch (DataIntegrityViolationException ex) {
            log.debug("Initial ADMIN bootstrap skipped after concurrent insert for {}", normalizedEmail);
        }
    }
}

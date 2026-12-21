package com.stackup.assessment_service.user.bootstrap;

import com.stackup.assessment_service.testsupport.TestcontainersConfiguration;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import com.stackup.assessment_service.user.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
    "app.auth.bootstrap-admin.email=Bootstrap.Admin@Example.com",
    "app.auth.bootstrap-admin.password=BootstrapSecret123!",
    "app.auth.bootstrap-admin.full-name=Seeded Admin"
})
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class AdminBootstrapIntegrationTest {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AdminBootstrapRunner adminBootstrapRunner;

    @AfterEach
    void cleanupSeededUser() {
        userRepository.deleteAll();
    }

    @Test
    void bootstrapsAdminOnStartupAndIsIdempotentOnRepeatRun() {
        User seeded = userRepository.findByEmailIgnoreCase("bootstrap.admin@example.com")
                .orElseThrow();

        assertThat(seeded.getRole()).isEqualTo(Role.ADMIN);
        assertThat(seeded.getFullName()).isEqualTo("Seeded Admin");
        assertThat(seeded.isEnabled()).isTrue();
        assertThat(seeded.isEmailVerified()).isTrue();
        assertThat(seeded.getEmailVerifiedAt()).isNotNull();
        assertThat(seeded.isMustChangePassword()).isTrue();
        assertThat(passwordEncoder.matches("BootstrapSecret123!", seeded.getPasswordHash())).isTrue();

        long countBefore = userRepository.count();
        adminBootstrapRunner.run(new DefaultApplicationArguments());
        assertThat(userRepository.count()).isEqualTo(countBefore);

        // Even if the admin's email is updated, re-running bootstrap will not recreate another ADMIN
        seeded.setEmail("owner@example.com");
        userRepository.save(seeded);
        adminBootstrapRunner.run(new DefaultApplicationArguments());
        assertThat(userRepository.count()).isEqualTo(countBefore);
        assertThat(userRepository.existsByEmailIgnoreCase("bootstrap.admin@example.com")).isFalse();
    }
}

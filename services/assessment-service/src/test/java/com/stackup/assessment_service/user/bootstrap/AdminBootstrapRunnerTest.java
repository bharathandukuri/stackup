package com.stackup.assessment_service.user.bootstrap;

import com.stackup.assessment_service.auth.config.AuthProperties;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import com.stackup.assessment_service.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminBootstrapRunnerTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Test
    void doesNothingWhenBootstrapAdminNotConfigured() {
        AdminBootstrapRunner runner = new AdminBootstrapRunner(
                properties(new AuthProperties.BootstrapAdmin("", "secret", "Admin")),
                userRepository,
                passwordEncoder);

        runner.run(new DefaultApplicationArguments());

        verifyNoInteractions(userRepository, passwordEncoder);
    }

    @Test
    void skipsWhenAnyAdminAlreadyExistsOrEmailExists() {
        AdminBootstrapRunner runner = new AdminBootstrapRunner(
                properties(new AuthProperties.BootstrapAdmin("admin@example.com", "secret", "Admin")),
                userRepository,
                passwordEncoder);
        when(userRepository.existsByRole(Role.ADMIN)).thenReturn(true);

        runner.run(new DefaultApplicationArguments());

        verify(userRepository, never()).saveAndFlush(any());
        verifyNoInteractions(passwordEncoder);

        when(userRepository.existsByRole(Role.ADMIN)).thenReturn(false);
        when(userRepository.existsByEmailIgnoreCase("admin@example.com")).thenReturn(true);

        runner.run(new DefaultApplicationArguments());

        verify(userRepository, never()).saveAndFlush(any());
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    void createsAdminWithNormalizedEmailDefaultFullNameAndMustChangePasswordWhenConfigured() {
        AdminBootstrapRunner runner = new AdminBootstrapRunner(
                properties(new AuthProperties.BootstrapAdmin("  Admin@Example.com ", "Secret123!", "  ")),
                userRepository,
                passwordEncoder);
        when(userRepository.existsByRole(Role.ADMIN)).thenReturn(false);
        when(userRepository.existsByEmailIgnoreCase("admin@example.com")).thenReturn(false);
        when(passwordEncoder.encode("Secret123!")).thenReturn("encoded-pass");

        runner.run(new DefaultApplicationArguments());

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(captor.capture());
        User created = captor.getValue();
        assertThat(created.getEmail()).isEqualTo("admin@example.com");
        assertThat(created.getPasswordHash()).isEqualTo("encoded-pass");
        assertThat(created.getFullName()).isEqualTo("Platform Admin");
        assertThat(created.getRole()).isEqualTo(Role.ADMIN);
        assertThat(created.isEnabled()).isTrue();
        assertThat(created.isEmailVerified()).isTrue();
        assertThat(created.isMustChangePassword()).isTrue();
    }

    private AuthProperties properties(AuthProperties.BootstrapAdmin bootstrapAdmin) {
        return new AuthProperties(
                "0123456789abcdef0123456789abcdef",
                Duration.ofMinutes(15),
                Duration.ofDays(7),
                "stackup_refresh_token",
                "/api/auth",
                false,
                bootstrapAdmin);
    }
}

package com.stackup.assessment_service.auth.service;

import com.stackup.assessment_service.auth.config.AuthProperties;
import com.stackup.assessment_service.auth.dto.ChangePasswordRequest;
import com.stackup.assessment_service.auth.dto.LoginRequest;
import com.stackup.assessment_service.auth.dto.RegisterRequest;
import com.stackup.assessment_service.auth.dto.RegisterResponse;
import com.stackup.assessment_service.auth.dto.ResetPasswordRequest;
import com.stackup.assessment_service.auth.exception.EmailNotVerifiedException;
import com.stackup.assessment_service.auth.exception.InvalidActionTokenException;
import com.stackup.assessment_service.auth.exception.InvalidRefreshTokenException;
import com.stackup.assessment_service.common.exception.ResourceNotFoundException;
import com.stackup.assessment_service.common.mail.event.SendEmailEvent;
import com.stackup.assessment_service.common.mail.model.EmailTemplate;
import com.stackup.assessment_service.common.token.model.ActionTokenPayload;
import com.stackup.assessment_service.common.token.model.TokenPurpose;
import com.stackup.assessment_service.common.token.service.ActionLinkBuilder;
import com.stackup.assessment_service.common.token.service.OneTimeTokenService;
import com.stackup.assessment_service.user.dto.UserResponse;
import com.stackup.assessment_service.user.exception.EmailAlreadyExistsException;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import com.stackup.assessment_service.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private AuthenticationManager authenticationManager;

    @Mock
    private JwtService jwtService;

    @Mock
    private RefreshTokenService refreshTokenService;

    @Mock
    private OneTimeTokenService oneTimeTokenService;

    @Mock
    private ActionLinkBuilder actionLinkBuilder;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private AuthProperties authProperties;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        authProperties = new AuthProperties(
                "0123456789abcdef0123456789abcdef",
                Duration.ofMinutes(15),
                Duration.ofDays(7),
                Duration.ofMinutes(30),
                Duration.ofMinutes(15),
                "stackup_refresh_token",
                "/api/auth",
                false,
                null);
        authService = new AuthService(
                userRepository,
                passwordEncoder,
                authenticationManager,
                jwtService,
                refreshTokenService,
                oneTimeTokenService,
                actionLinkBuilder,
                authProperties,
                eventPublisher);
    }

    @Test
    void registerNormalizesEmailCreatesUnverifiedCandidateAndSendsVerificationEmail() {
        RegisterRequest request = new RegisterRequest(
                "  Alice@Example.COM ", "StrongPass123!", "  Alice Smith  ");
        UUID userId = UUID.randomUUID();
        when(userRepository.existsByEmailIgnoreCase("alice@example.com")).thenReturn(false);
        when(passwordEncoder.encode("StrongPass123!")).thenReturn("hashed-pw");
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(userId);
            u.setCreatedAt(Instant.now());
            return u;
        });
        when(oneTimeTokenService.issue(
                TokenPurpose.EMAIL_VERIFICATION,
                userId,
                "alice@example.com",
                Duration.ofMinutes(30))).thenReturn("verify-tok");
        when(actionLinkBuilder.emailVerificationUrl("verify-tok"))
                .thenReturn("https://stackup.local/verify-email?token=verify-tok");

        RegisterResponse result = authService.register(request);

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(userCaptor.capture());
        User persisted = userCaptor.getValue();
        assertThat(persisted.getEmail()).isEqualTo("alice@example.com");
        assertThat(persisted.getFullName()).isEqualTo("Alice Smith");
        assertThat(persisted.getPasswordHash()).isEqualTo("hashed-pw");
        assertThat(persisted.getRole()).isEqualTo(Role.CANDIDATE);
        assertThat(persisted.isEnabled()).isTrue();
        assertThat(persisted.isEmailVerified()).isFalse();

        assertThat(result.user().email()).isEqualTo("alice@example.com");
        assertThat(result.user().emailVerified()).isFalse();

        ArgumentCaptor<SendEmailEvent> eventCaptor = ArgumentCaptor.forClass(SendEmailEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        assertThat(eventCaptor.getValue().recipient()).isEqualTo("alice@example.com");
        assertThat(eventCaptor.getValue().template()).isInstanceOf(EmailTemplate.VerifyEmail.class);
        verifyNoInteractions(jwtService, refreshTokenService);
    }

    @Test
    void registerThrowsWhenEmailAlreadyExists() {
        RegisterRequest request = new RegisterRequest("dup@example.com", "StrongPass123!", "Dup");
        when(userRepository.existsByEmailIgnoreCase("dup@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(EmailAlreadyExistsException.class)
                .hasMessageContaining("already exists");

        verifyNoInteractions(passwordEncoder, jwtService, refreshTokenService, oneTimeTokenService, eventPublisher);
    }

    @Test
    void registerTranslatesDataIntegrityViolationIntoEmailAlreadyExistsException() {
        RegisterRequest request = new RegisterRequest("race@example.com", "StrongPass123!", "Race");
        when(userRepository.existsByEmailIgnoreCase("race@example.com")).thenReturn(false);
        when(passwordEncoder.encode("StrongPass123!")).thenReturn("hash");
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("unique violation"));

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(EmailAlreadyExistsException.class);

        verifyNoInteractions(jwtService, refreshTokenService, oneTimeTokenService, eventPublisher);
    }

    @Test
    void registerRejectsHoneypotRequestsWithoutTouchingRepositoriesOrEmail() {
        RegisterRequest request = new RegisterRequest(
                "bot@example.com", "StrongPass123!", "Bot", "https://spam.example.com");

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid registration");

        verifyNoInteractions(userRepository, passwordEncoder, jwtService, refreshTokenService, oneTimeTokenService,
                eventPublisher);
    }

    @Test
    void loginAuthenticatesVerifiedUserAndRejectsUnverifiedUser() {
        UUID userId = UUID.randomUUID();
        User verifiedUser = buildUser(userId, "bob@example.com", Role.CREATOR, true, true);
        LoginRequest request = new LoginRequest(" BOB@Example.com ", "Secret123!");
        when(userRepository.findByEmailIgnoreCase("bob@example.com")).thenReturn(Optional.of(verifiedUser));
        when(jwtService.generateAccessToken(verifiedUser)).thenReturn("jwt-token");
        when(jwtService.accessTokenExpiresInSeconds()).thenReturn(900L);
        when(refreshTokenService.issue(userId)).thenReturn("refresh-token");

        AuthService.AuthResult result = authService.login(request);

        verify(authenticationManager).authenticate(
                new UsernamePasswordAuthenticationToken("bob@example.com", "Secret123!"));
        assertThat(result.response().accessToken()).isEqualTo("jwt-token");
        assertThat(result.response().user().role()).isEqualTo(Role.CREATOR);
        assertThat(result.refreshToken()).isEqualTo("refresh-token");

        User unverifiedUser = buildUser(userId, "bob@example.com", Role.CREATOR, true, false);
        when(userRepository.findByEmailIgnoreCase("bob@example.com")).thenReturn(Optional.of(unverifiedUser));

        assertThatThrownBy(() -> authService.login(request))
                .isInstanceOf(EmailNotVerifiedException.class);
    }

    @Test
    void loginPropagatesAuthenticationExceptionWithoutIssuingTokens() {
        LoginRequest request = new LoginRequest("bob@example.com", "wrong");
        when(authenticationManager.authenticate(any()))
                .thenThrow(new BadCredentialsException("bad"));

        assertThatThrownBy(() -> authService.login(request))
                .isInstanceOf(BadCredentialsException.class);

        verifyNoInteractions(jwtService, refreshTokenService);
    }

    @Test
    void verifyEmailMarksUserVerifiedAndPublishesWelcomeEmailOnce() {
        UUID userId = UUID.randomUUID();
        User unverified = buildUser(userId, "alice@example.com", Role.CANDIDATE, true, false);
        when(oneTimeTokenService.consume(TokenPurpose.EMAIL_VERIFICATION, "good-token"))
                .thenReturn(Optional.of(new ActionTokenPayload(
                        userId, TokenPurpose.EMAIL_VERIFICATION, "alice@example.com", Instant.now())));
        when(userRepository.findById(userId)).thenReturn(Optional.of(unverified));
        when(actionLinkBuilder.dashboardUrl()).thenReturn("https://stackup.local/");

        authService.verifyEmail("good-token");

        assertThat(unverified.isEmailVerified()).isTrue();
        assertThat(unverified.getEmailVerifiedAt()).isNotNull();
        verify(userRepository).save(unverified);
        ArgumentCaptor<SendEmailEvent> eventCaptor = ArgumentCaptor.forClass(SendEmailEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        assertThat(eventCaptor.getValue().template()).isInstanceOf(EmailTemplate.WelcomeEmail.class);

        when(oneTimeTokenService.consume(TokenPurpose.EMAIL_VERIFICATION, "bad-token"))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> authService.verifyEmail("bad-token"))
                .isInstanceOf(InvalidActionTokenException.class);
    }

    @Test
    void resendVerificationAndForgotPasswordIgnoreMissingOrIneligibleUsersWithoutEnumeration() {
        when(userRepository.findByEmailIgnoreCase("missing@example.com")).thenReturn(Optional.empty());
        authService.resendVerification("missing@example.com");
        authService.forgotPassword("missing@example.com");

        User alreadyVerified = buildUser(UUID.randomUUID(), "ok@example.com", Role.CANDIDATE, true, true);
        when(userRepository.findByEmailIgnoreCase("ok@example.com")).thenReturn(Optional.of(alreadyVerified));
        authService.resendVerification("ok@example.com");
        verifyNoInteractions(oneTimeTokenService, eventPublisher);

        when(oneTimeTokenService.issue(
                TokenPurpose.PASSWORD_RESET,
                alreadyVerified.getId(),
                "ok@example.com",
                Duration.ofMinutes(15))).thenReturn("reset-tok");
        when(actionLinkBuilder.passwordResetUrl("reset-tok"))
                .thenReturn("https://stackup.local/reset-password?token=reset-tok");

        authService.forgotPassword("  OK@Example.com ");

        ArgumentCaptor<SendEmailEvent> resetCaptor = ArgumentCaptor.forClass(SendEmailEvent.class);
        verify(eventPublisher).publishEvent(resetCaptor.capture());
        assertThat(resetCaptor.getValue().template()).isInstanceOf(EmailTemplate.PasswordResetEmail.class);
    }

    @Test
    void resetPasswordUpdatesPasswordRevokesRefreshTokensAndVerifiesIfNeeded() {
        UUID userId = UUID.randomUUID();
        User user = buildUser(userId, "alice@example.com", Role.CANDIDATE, true, false);
        when(oneTimeTokenService.consume(TokenPurpose.PASSWORD_RESET, "reset-tok"))
                .thenReturn(Optional.of(new ActionTokenPayload(
                        userId, TokenPurpose.PASSWORD_RESET, "alice@example.com", Instant.now())));
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(passwordEncoder.encode("NewStrongPass123!")).thenReturn("new-hash");
        when(actionLinkBuilder.dashboardUrl()).thenReturn("https://stackup.local/");

        authService.resetPassword(new ResetPasswordRequest("reset-tok", "NewStrongPass123!"));

        assertThat(user.getPasswordHash()).isEqualTo("new-hash");
        assertThat(user.isEmailVerified()).isTrue();
        verify(oneTimeTokenService).revokeActive(TokenPurpose.EMAIL_VERIFICATION, userId);
        verify(refreshTokenService).revokeAllForUser(userId);
        verify(userRepository).save(user);
        verify(eventPublisher).publishEvent(any(SendEmailEvent.class));
    }

    @Test
    void refreshConsumesOldTokenAndRotatesTokensForEnabledVerifiedUser() {
        UUID userId = UUID.randomUUID();
        User user = buildUser(userId, "alice@example.com", Role.CANDIDATE, true, true);
        when(refreshTokenService.consume("old-token")).thenReturn(Optional.of(userId));
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(jwtService.generateAccessToken(user)).thenReturn("new-jwt");
        when(jwtService.accessTokenExpiresInSeconds()).thenReturn(900L);
        when(refreshTokenService.issue(userId)).thenReturn("new-refresh");

        AuthService.AuthResult result = authService.refresh("old-token");

        assertThat(result.response().accessToken()).isEqualTo("new-jwt");
        assertThat(result.refreshToken()).isEqualTo("new-refresh");
    }

    @Test
    void refreshThrowsWhenTokenInvalidOrExpired() {
        when(refreshTokenService.consume("bad-token")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.refresh("bad-token"))
                .isInstanceOf(InvalidRefreshTokenException.class);

        verifyNoInteractions(userRepository, jwtService);
    }

    @Test
    void refreshThrowsWhenUserNoLongerExists() {
        UUID userId = UUID.randomUUID();
        when(refreshTokenService.consume("orphan-token")).thenReturn(Optional.of(userId));
        when(userRepository.findById(userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.refresh("orphan-token"))
                .isInstanceOf(InvalidRefreshTokenException.class)
                .hasMessageContaining("no longer exists");

        verifyNoInteractions(jwtService);
    }

    @Test
    void refreshThrowsDisabledExceptionWhenUserDisabled() {
        UUID userId = UUID.randomUUID();
        User disabledUser = buildUser(userId, "disabled@example.com", Role.CANDIDATE, false, true);
        when(refreshTokenService.consume("valid-token")).thenReturn(Optional.of(userId));
        when(userRepository.findById(userId)).thenReturn(Optional.of(disabledUser));

        assertThatThrownBy(() -> authService.refresh("valid-token"))
                .isInstanceOf(DisabledException.class);

        verifyNoInteractions(jwtService);
    }

    @Test
    void logoutRevokesRefreshToken() {
        authService.logout("raw-token");

        verify(refreshTokenService).revoke("raw-token");
    }

    @Test
    void getCurrentUserReturnsDtoOrThrowsNotFound() {
        UUID userId = UUID.randomUUID();
        User user = buildUser(userId, "me@example.com", Role.ADMIN, true, true);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));

        UserResponse response = authService.getCurrentUser(userId);
        assertThat(response.id()).isEqualTo(userId);
        assertThat(response.email()).isEqualTo("me@example.com");

        UUID missingId = UUID.randomUUID();
        when(userRepository.findById(missingId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> authService.getCurrentUser(missingId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void changePasswordValidatesCurrentAndNewPasswordClearsFlagAndRotatesTokens() {
        UUID userId = UUID.randomUUID();
        User user = buildUser(userId, "admin@example.com", Role.ADMIN, true, true);
        user.setMustChangePassword(true);
        user.setPasswordHash("current-hash");
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("wrong-pass", "current-hash")).thenReturn(false);

        assertThatThrownBy(() -> authService.changePassword(
                userId, new ChangePasswordRequest("wrong-pass", "NewStrongPass123!")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("incorrect");

        when(passwordEncoder.matches("current-pass", "current-hash")).thenReturn(true);
        when(passwordEncoder.matches("current-pass", "current-hash")).thenReturn(true);
        assertThatThrownBy(() -> authService.changePassword(
                userId, new ChangePasswordRequest("current-pass", "current-pass")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("different");

        when(passwordEncoder.matches("NewStrongPass123!", "current-hash")).thenReturn(false);
        when(passwordEncoder.encode("NewStrongPass123!")).thenReturn("new-hash");
        when(userRepository.save(user)).thenReturn(user);
        when(jwtService.generateAccessToken(user)).thenReturn("fresh-jwt");
        when(jwtService.accessTokenExpiresInSeconds()).thenReturn(900L);
        when(refreshTokenService.issue(userId)).thenReturn("fresh-refresh");

        AuthService.AuthResult result = authService.changePassword(
                userId, new ChangePasswordRequest("current-pass", "NewStrongPass123!"));

        assertThat(user.getPasswordHash()).isEqualTo("new-hash");
        assertThat(user.isMustChangePassword()).isFalse();
        verify(refreshTokenService).revokeAllForUser(userId);
        assertThat(result.response().accessToken()).isEqualTo("fresh-jwt");
        assertThat(result.response().user().mustChangePassword()).isFalse();
        assertThat(result.refreshToken()).isEqualTo("fresh-refresh");
    }

    private User buildUser(UUID id, String email, Role role, boolean enabled, boolean emailVerified) {
        User user = new User();
        user.setId(id);
        user.setEmail(email);
        user.setFullName("Test User");
        user.setPasswordHash("hash");
        user.setRole(role);
        user.setEnabled(enabled);
        user.setEmailVerified(emailVerified);
        if (emailVerified) {
            user.setEmailVerifiedAt(Instant.now());
        }
        user.setCreatedAt(Instant.now());
        return user;
    }
}

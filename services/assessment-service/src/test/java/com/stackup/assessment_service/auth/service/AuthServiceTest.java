package com.stackup.assessment_service.auth.service;

import com.stackup.assessment_service.auth.dto.LoginRequest;
import com.stackup.assessment_service.auth.dto.RegisterRequest;
import com.stackup.assessment_service.auth.exception.InvalidRefreshTokenException;
import com.stackup.assessment_service.common.exception.ResourceNotFoundException;
import com.stackup.assessment_service.user.dto.UserResponse;
import com.stackup.assessment_service.user.exception.EmailAlreadyExistsException;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import com.stackup.assessment_service.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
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

    @InjectMocks
    private AuthService authService;

    @Test
    void registerNormalizesEmailCreatesCandidateAndIssuesTokens() {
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
        when(jwtService.generateAccessToken(any(User.class))).thenReturn("access-jwt");
        when(jwtService.accessTokenExpiresInSeconds()).thenReturn(900L);
        when(refreshTokenService.issue(userId)).thenReturn("raw-refresh");

        AuthService.AuthResult result = authService.register(request);

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(userCaptor.capture());
        User persisted = userCaptor.getValue();
        assertThat(persisted.getEmail()).isEqualTo("alice@example.com");
        assertThat(persisted.getFullName()).isEqualTo("Alice Smith");
        assertThat(persisted.getPasswordHash()).isEqualTo("hashed-pw");
        assertThat(persisted.getRole()).isEqualTo(Role.CANDIDATE);
        assertThat(persisted.isEnabled()).isTrue();

        assertThat(result.refreshToken()).isEqualTo("raw-refresh");
        assertThat(result.response().accessToken()).isEqualTo("access-jwt");
        assertThat(result.response().tokenType()).isEqualTo("Bearer");
        assertThat(result.response().expiresIn()).isEqualTo(900L);
        assertThat(result.response().user().email()).isEqualTo("alice@example.com");
    }

    @Test
    void registerThrowsWhenEmailAlreadyExists() {
        RegisterRequest request = new RegisterRequest("dup@example.com", "StrongPass123!", "Dup");
        when(userRepository.existsByEmailIgnoreCase("dup@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(EmailAlreadyExistsException.class)
                .hasMessageContaining("already exists");

        verifyNoInteractions(passwordEncoder, jwtService, refreshTokenService);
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

        verifyNoInteractions(jwtService, refreshTokenService);
    }

    @Test
    void loginAuthenticatesNormalizedEmailAndIssuesTokens() {
        UUID userId = UUID.randomUUID();
        User user = buildUser(userId, "bob@example.com", Role.CREATOR, true);
        LoginRequest request = new LoginRequest(" BOB@Example.com ", "Secret123!");
        when(userRepository.findByEmailIgnoreCase("bob@example.com")).thenReturn(Optional.of(user));
        when(jwtService.generateAccessToken(user)).thenReturn("jwt-token");
        when(jwtService.accessTokenExpiresInSeconds()).thenReturn(900L);
        when(refreshTokenService.issue(userId)).thenReturn("refresh-token");

        AuthService.AuthResult result = authService.login(request);

        verify(authenticationManager).authenticate(
                new UsernamePasswordAuthenticationToken("bob@example.com", "Secret123!"));
        assertThat(result.response().accessToken()).isEqualTo("jwt-token");
        assertThat(result.response().user().role()).isEqualTo(Role.CREATOR);
        assertThat(result.refreshToken()).isEqualTo("refresh-token");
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
    void refreshConsumesOldTokenAndRotatesTokensForEnabledUser() {
        UUID userId = UUID.randomUUID();
        User user = buildUser(userId, "alice@example.com", Role.CANDIDATE, true);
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
        User disabledUser = buildUser(userId, "disabled@example.com", Role.CANDIDATE, false);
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
        User user = buildUser(userId, "me@example.com", Role.ADMIN, true);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));

        UserResponse response = authService.getCurrentUser(userId);
        assertThat(response.id()).isEqualTo(userId);
        assertThat(response.email()).isEqualTo("me@example.com");

        UUID missingId = UUID.randomUUID();
        when(userRepository.findById(missingId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> authService.getCurrentUser(missingId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private User buildUser(UUID id, String email, Role role, boolean enabled) {
        User user = new User();
        user.setId(id);
        user.setEmail(email);
        user.setFullName("Test User");
        user.setPasswordHash("hash");
        user.setRole(role);
        user.setEnabled(enabled);
        user.setCreatedAt(Instant.now());
        return user;
    }
}

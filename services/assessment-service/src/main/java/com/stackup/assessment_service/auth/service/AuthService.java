package com.stackup.assessment_service.auth.service;

import com.stackup.assessment_service.auth.config.AuthProperties;
import com.stackup.assessment_service.auth.dto.AuthResponse;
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
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final OneTimeTokenService oneTimeTokenService;
    private final ActionLinkBuilder actionLinkBuilder;
    private final AuthProperties authProperties;
    private final ApplicationEventPublisher eventPublisher;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            AuthenticationManager authenticationManager,
            JwtService jwtService,
            RefreshTokenService refreshTokenService,
            OneTimeTokenService oneTimeTokenService,
            ActionLinkBuilder actionLinkBuilder,
            AuthProperties authProperties,
            ApplicationEventPublisher eventPublisher) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
        this.refreshTokenService = refreshTokenService;
        this.oneTimeTokenService = oneTimeTokenService;
        this.actionLinkBuilder = actionLinkBuilder;
        this.authProperties = authProperties;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public RegisterResponse register(RegisterRequest request) {
        if (request.website() != null && !request.website().isBlank()) {
            throw new IllegalArgumentException("Invalid registration request");
        }
        String normalizedEmail = normalizeEmail(request.email());
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new EmailAlreadyExistsException("An account with this email already exists");
        }

        User user = new User();
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setFullName(request.fullName().trim());
        user.setRole(Role.CANDIDATE);
        user.setEnabled(true);
        user.setEmailVerified(false);

        User saved;
        try {
            saved = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            throw new EmailAlreadyExistsException("An account with this email already exists");
        }

        publishVerificationEmail(saved);
        return new RegisterResponse(
                "Registration successful. Please check your email to verify your account.",
                UserResponse.from(saved));
    }

    public AuthResult login(LoginRequest request) {
        String normalizedEmail = normalizeEmail(request.email());
        authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(normalizedEmail, request.password()));

        User user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        if (!user.isEmailVerified()) {
            throw new EmailNotVerifiedException("Please verify your email address before signing in");
        }

        return issueTokens(user);
    }

    public AuthResult refresh(String rawRefreshToken) {
        UUID userId = refreshTokenService.consume(rawRefreshToken)
                .orElseThrow(() -> new InvalidRefreshTokenException("Refresh token is missing, invalid, or expired"));

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new InvalidRefreshTokenException("Account no longer exists"));

        if (!user.isEnabled()) {
            throw new DisabledException("Account is disabled");
        }
        if (!user.isEmailVerified()) {
            throw new EmailNotVerifiedException("Please verify your email address before signing in");
        }

        return issueTokens(user);
    }

    public void logout(String rawRefreshToken) {
        refreshTokenService.revoke(rawRefreshToken);
    }

    @Transactional
    public void verifyEmail(String rawToken) {
        ActionTokenPayload payload = oneTimeTokenService
                .consume(TokenPurpose.EMAIL_VERIFICATION, rawToken)
                .orElseThrow(() -> new InvalidActionTokenException("Verification link is invalid or has expired"));

        User user = userRepository.findById(payload.userId())
                .orElseThrow(() -> new InvalidActionTokenException("Account no longer exists"));

        if (!user.isEnabled()) {
            throw new DisabledException("Account is disabled");
        }

        if (!user.isEmailVerified()) {
            user.setEmailVerified(true);
            user.setEmailVerifiedAt(Instant.now());
            userRepository.save(user);
            publishWelcomeEmail(user);
        }
    }

    @Transactional(readOnly = true)
    public void resendVerification(String rawEmail) {
        String normalizedEmail = normalizeEmail(rawEmail);
        userRepository.findByEmailIgnoreCase(normalizedEmail)
                .filter(User::isEnabled)
                .filter(user -> !user.isEmailVerified())
                .ifPresent(this::publishVerificationEmail);
    }

    @Transactional(readOnly = true)
    public void forgotPassword(String rawEmail) {
        String normalizedEmail = normalizeEmail(rawEmail);
        userRepository.findByEmailIgnoreCase(normalizedEmail)
                .filter(User::isEnabled)
                .ifPresent(this::publishPasswordResetEmail);
    }

    @Transactional
    public void resetPassword(ResetPasswordRequest request) {
        ActionTokenPayload payload = oneTimeTokenService
                .consume(TokenPurpose.PASSWORD_RESET, request.token())
                .orElseThrow(() -> new InvalidActionTokenException("Password reset link is invalid or has expired"));

        User user = userRepository.findById(payload.userId())
                .orElseThrow(() -> new InvalidActionTokenException("Account no longer exists"));

        if (!user.isEnabled()) {
            throw new DisabledException("Account is disabled");
        }

        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setMustChangePassword(false);
        boolean newlyVerified = false;
        if (!user.isEmailVerified()) {
            user.setEmailVerified(true);
            user.setEmailVerifiedAt(Instant.now());
            newlyVerified = true;
            oneTimeTokenService.revokeActive(TokenPurpose.EMAIL_VERIFICATION, user.getId());
        }
        userRepository.save(user);
        refreshTokenService.revokeAllForUser(user.getId());

        if (newlyVerified) {
            publishWelcomeEmail(user);
        }
    }

    @Transactional
    public AuthResult changePassword(UUID userId, ChangePasswordRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        if (!user.isEnabled()) {
            throw new DisabledException("Account is disabled");
        }
        if (!user.isEmailVerified()) {
            throw new EmailNotVerifiedException("Please verify your email address before signing in");
        }
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new IllegalArgumentException("Current password is incorrect");
        }
        if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw new IllegalArgumentException("New password must be different from your current password");
        }

        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setMustChangePassword(false);
        User saved = userRepository.save(user);
        refreshTokenService.revokeAllForUser(saved.getId());
        return issueTokens(saved);
    }

    @Transactional(readOnly = true)
    public UserResponse getCurrentUser(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        return UserResponse.from(user);
    }

    private void publishVerificationEmail(User user) {
        String rawToken = oneTimeTokenService.issue(
                TokenPurpose.EMAIL_VERIFICATION,
                user.getId(),
                user.getEmail(),
                authProperties.emailVerificationTtl());
        String link = actionLinkBuilder.emailVerificationUrl(rawToken);
        long expiresInMinutes = Math.max(1L, authProperties.emailVerificationTtl().toMinutes());
        eventPublisher.publishEvent(new SendEmailEvent(
                user.getEmail(),
                new EmailTemplate.VerifyEmail(user.getFullName(), link, expiresInMinutes)));
    }

    private void publishPasswordResetEmail(User user) {
        String rawToken = oneTimeTokenService.issue(
                TokenPurpose.PASSWORD_RESET,
                user.getId(),
                user.getEmail(),
                authProperties.passwordResetTtl());
        String link = actionLinkBuilder.passwordResetUrl(rawToken);
        long expiresInMinutes = Math.max(1L, authProperties.passwordResetTtl().toMinutes());
        eventPublisher.publishEvent(new SendEmailEvent(
                user.getEmail(),
                new EmailTemplate.PasswordResetEmail(user.getFullName(), link, expiresInMinutes)));
    }

    private void publishWelcomeEmail(User user) {
        eventPublisher.publishEvent(new SendEmailEvent(
                user.getEmail(),
                new EmailTemplate.WelcomeEmail(user.getFullName(), actionLinkBuilder.dashboardUrl())));
    }

    private AuthResult issueTokens(User user) {
        String accessToken = jwtService.generateAccessToken(user);
        String refreshToken = refreshTokenService.issue(user.getId());
        AuthResponse response = new AuthResponse(
                accessToken,
                "Bearer",
                jwtService.accessTokenExpiresInSeconds(),
                UserResponse.from(user));
        return new AuthResult(response, refreshToken);
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    public record AuthResult(AuthResponse response, String refreshToken) {}
}

package com.stackup.assessment_service.user.service;

import com.stackup.assessment_service.auth.config.AuthProperties;
import com.stackup.assessment_service.auth.service.RefreshTokenService;
import com.stackup.assessment_service.common.exception.ResourceNotFoundException;
import com.stackup.assessment_service.common.mail.event.SendEmailEvent;
import com.stackup.assessment_service.common.mail.model.EmailTemplate;
import com.stackup.assessment_service.common.token.model.TokenPurpose;
import com.stackup.assessment_service.common.token.service.ActionLinkBuilder;
import com.stackup.assessment_service.common.token.service.OneTimeTokenService;
import com.stackup.assessment_service.user.dto.BulkUserActionResponse;
import com.stackup.assessment_service.user.dto.CreateUserRequest;
import com.stackup.assessment_service.user.dto.UpdateUserRequest;
import com.stackup.assessment_service.user.dto.UserPageResponse;
import com.stackup.assessment_service.user.dto.UserQuery;
import com.stackup.assessment_service.user.dto.UserResponse;
import com.stackup.assessment_service.user.dto.UserStatsResponse;
import com.stackup.assessment_service.user.exception.EmailAlreadyExistsException;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import com.stackup.assessment_service.user.repository.UserRepository;
import com.stackup.assessment_service.user.repository.UserSpecifications;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final RefreshTokenService refreshTokenService;
    private final PasswordEncoder passwordEncoder;
    private final OneTimeTokenService oneTimeTokenService;
    private final ActionLinkBuilder actionLinkBuilder;
    private final AuthProperties authProperties;
    private final ApplicationEventPublisher eventPublisher;

    public UserService(
            UserRepository userRepository,
            RefreshTokenService refreshTokenService,
            PasswordEncoder passwordEncoder,
            OneTimeTokenService oneTimeTokenService,
            ActionLinkBuilder actionLinkBuilder,
            AuthProperties authProperties,
            ApplicationEventPublisher eventPublisher) {
        this.userRepository = userRepository;
        this.refreshTokenService = refreshTokenService;
        this.passwordEncoder = passwordEncoder;
        this.oneTimeTokenService = oneTimeTokenService;
        this.actionLinkBuilder = actionLinkBuilder;
        this.authProperties = authProperties;
        this.eventPublisher = eventPublisher;
    }

    @Transactional(readOnly = true)
    public UserPageResponse listUsers(UserQuery query) {
        Pageable pageable = PageRequest.of(
                query.normalizedPage(),
                query.normalizedSize(),
                resolveSort(query.sortBy(), query.sortDir()));

        Page<User> page = userRepository.findAll(
                UserSpecifications.withFilters(
                        query.search(),
                        query.roles(),
                        query.enabled(),
                        query.emailVerified()),
                pageable);

        UserStatsResponse stats = userRepository.fetchUserStats();
        List<UserResponse> content = page.getContent().stream()
                .map(UserResponse::from)
                .toList();

        return new UserPageResponse(
                content,
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages(),
                page.isFirst(),
                page.isLast(),
                stats);
    }

    @Transactional(readOnly = true)
    public UserResponse getUser(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        return UserResponse.from(user);
    }

    @Transactional
    public UserResponse createUser(CreateUserRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new EmailAlreadyExistsException("An account with this email already exists");
        }

        User user = new User();
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setFullName(request.fullName().trim());
        user.setRole(request.role());
        user.setEnabled(true);
        user.setMustChangePassword(request.mustChangePassword());
        if (request.emailVerified()) {
            user.setEmailVerified(true);
            user.setEmailVerifiedAt(Instant.now());
        } else {
            user.setEmailVerified(false);
        }

        User saved;
        try {
            saved = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            throw new EmailAlreadyExistsException("An account with this email already exists");
        }

        if (!saved.isEmailVerified()) {
            publishVerificationEmail(saved);
        }

        return UserResponse.from(saved);
    }

    @Transactional
    public UserResponse updateUser(UUID targetUserId, UpdateUserRequest request, UUID actorUserId) {
        if (targetUserId.equals(actorUserId)) {
            throw new IllegalArgumentException("You cannot modify your own account details");
        }

        User user = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        boolean emailChanged = !normalizedEmail.equals(user.getEmail());
        if (emailChanged && userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new EmailAlreadyExistsException("An account with this email already exists");
        }

        boolean wasEnabled = user.isEnabled();
        boolean passwordChanged = false;
        if (request.password() != null) {
            if (request.password().trim().isEmpty()) {
                throw new IllegalArgumentException("Password must not be blank");
            }
            user.setPasswordHash(passwordEncoder.encode(request.password()));
            passwordChanged = true;
        }

        user.setEmail(normalizedEmail);
        user.setFullName(request.fullName().trim());
        user.setRole(request.role());
        user.setEnabled(request.enabled());
        user.setMustChangePassword(request.mustChangePassword());

        if (request.emailVerified() && !user.isEmailVerified()) {
            user.setEmailVerified(true);
            user.setEmailVerifiedAt(Instant.now());
        } else if (!request.emailVerified() && user.isEmailVerified()) {
            user.setEmailVerified(false);
            user.setEmailVerifiedAt(null);
        }

        User saved;
        try {
            saved = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            throw new EmailAlreadyExistsException("An account with this email already exists");
        }

        if ((wasEnabled && !saved.isEnabled()) || passwordChanged || emailChanged) {
            refreshTokenService.revokeAllForUser(targetUserId);
        }
        if (saved.isEmailVerified() || emailChanged) {
            oneTimeTokenService.revokeActive(TokenPurpose.EMAIL_VERIFICATION, targetUserId);
        }
        if (emailChanged) {
            oneTimeTokenService.revokeActive(TokenPurpose.PASSWORD_RESET, targetUserId);
        }

        return UserResponse.from(saved);
    }

    @Transactional
    public void resendVerificationEmail(UUID targetUserId) {
        User user = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        if (user.isEmailVerified()) {
            throw new IllegalArgumentException("User email address is already verified");
        }

        publishVerificationEmail(user);
    }

    @Transactional
    public void deleteUser(UUID targetUserId, UUID actorUserId) {
        if (targetUserId.equals(actorUserId)) {
            throw new IllegalArgumentException("You cannot delete your own account");
        }

        User user = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        revokeAllTokensForUser(targetUserId);

        userRepository.delete(user);
        userRepository.flush();
    }

    @Transactional
    public BulkUserActionResponse bulkUpdateStatus(List<UUID> rawIds, boolean enabled, UUID actorUserId) {
        List<User> users = loadUsersExcludingSelf(
                rawIds, actorUserId, "You cannot change your own account status");

        for (User user : users) {
            user.setEnabled(enabled);
        }
        userRepository.saveAllAndFlush(users);

        if (!enabled) {
            for (User user : users) {
                refreshTokenService.revokeAllForUser(user.getId());
            }
        }

        return new BulkUserActionResponse(users.size());
    }

    @Transactional
    public BulkUserActionResponse bulkDeleteUsers(List<UUID> rawIds, UUID actorUserId) {
        List<User> users = loadUsersExcludingSelf(
                rawIds, actorUserId, "You cannot delete your own account");

        for (User user : users) {
            revokeAllTokensForUser(user.getId());
        }

        userRepository.deleteAll(users);
        userRepository.flush();
        return new BulkUserActionResponse(users.size());
    }

    @Transactional
    public UserResponse updateRole(UUID targetUserId, Role newRole, UUID actorUserId) {
        if (targetUserId.equals(actorUserId)) {
            throw new IllegalArgumentException("You cannot modify your own role");
        }

        User user = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        user.setRole(newRole);
        User saved = userRepository.save(user);
        return UserResponse.from(saved);
    }

    @Transactional
    public UserResponse updateStatus(UUID targetUserId, boolean enabled, UUID actorUserId) {
        if (targetUserId.equals(actorUserId)) {
            throw new IllegalArgumentException("You cannot change your own account status");
        }

        User user = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        user.setEnabled(enabled);
        User saved = userRepository.save(user);

        if (!enabled) {
            refreshTokenService.revokeAllForUser(targetUserId);
        }

        return UserResponse.from(saved);
    }

    private List<User> loadUsersExcludingSelf(
            List<UUID> rawIds, UUID actorUserId, String selfErrorMessage) {
        List<UUID> distinctIds = rawIds.stream().distinct().toList();
        if (distinctIds.contains(actorUserId)) {
            throw new IllegalArgumentException(selfErrorMessage);
        }

        List<User> users = userRepository.findAllById(distinctIds);
        if (users.size() != distinctIds.size()) {
            throw new ResourceNotFoundException("One or more selected users were not found");
        }
        return users;
    }

    private void revokeAllTokensForUser(UUID userId) {
        refreshTokenService.revokeAllForUser(userId);
        oneTimeTokenService.revokeActive(TokenPurpose.EMAIL_VERIFICATION, userId);
        oneTimeTokenService.revokeActive(TokenPurpose.PASSWORD_RESET, userId);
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

    private Sort resolveSort(String sortBy, String sortDir) {
        String property = switch (sortBy == null ? "" : sortBy.trim()) {
            case "user", "fullName" -> "fullName";
            case "email" -> "email";
            case "role" -> "role";
            case "enabled" -> "enabled";
            case "emailVerified" -> "emailVerified";
            default -> "createdAt";
        };
        Sort.Direction direction = "asc".equalsIgnoreCase(sortDir)
                ? Sort.Direction.ASC
                : Sort.Direction.DESC;

        List<Sort.Order> orders = new ArrayList<>();
        Sort.Order primary = new Sort.Order(direction, property);
        if ("fullName".equals(property) || "email".equals(property)) {
            primary = primary.ignoreCase();
        }
        orders.add(primary);
        if (!"createdAt".equals(property)) {
            orders.add(Sort.Order.desc("createdAt"));
        }
        orders.add(Sort.Order.asc("id"));
        return Sort.by(orders);
    }
}

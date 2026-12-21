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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private RefreshTokenService refreshTokenService;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private OneTimeTokenService oneTimeTokenService;

    @Mock
    private ActionLinkBuilder actionLinkBuilder;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private UserService userService;

    @BeforeEach
    void setUp() {
        AuthProperties authProperties = new AuthProperties(
                "test-jwt-secret-key-at-least-32-chars",
                Duration.ofMinutes(15),
                Duration.ofDays(7),
                Duration.ofHours(24),
                Duration.ofMinutes(30),
                "stackup_refresh_token",
                "/auth",
                false,
                null);
        userService = new UserService(
                userRepository,
                refreshTokenService,
                passwordEncoder,
                oneTimeTokenService,
                actionLinkBuilder,
                authProperties,
                eventPublisher);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listUsersReturnsPagedContentNormalizedBoundsAndStats() {
        User first = buildUser(UUID.randomUUID(), "first@example.com", Role.ADMIN, true);
        User second = buildUser(UUID.randomUUID(), "second@example.com", Role.CANDIDATE, true);
        UserStatsResponse stats = new UserStatsResponse(25, 22, 3, 20, 5, 2, 4, 19);
        Pageable capturedPageableExpected = PageRequest.of(0, 2);

        when(userRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(first, second), capturedPageableExpected, 25));
        when(userRepository.fetchUserStats()).thenReturn(stats);

        UserPageResponse response = userService.listUsers(new UserQuery(
                -3,
                500,
                "first",
                List.of(Role.ADMIN),
                true,
                true,
                "user",
                "asc"));

        assertThat(response.content()).hasSize(2);
        assertThat(response.content().get(0).email()).isEqualTo("first@example.com");
        assertThat(response.totalElements()).isEqualTo(25);
        assertThat(response.stats()).isEqualTo(stats);

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(userRepository).findAll(any(Specification.class), pageableCaptor.capture());
        Pageable actualPageable = pageableCaptor.getValue();
        assertThat(actualPageable.getPageNumber()).isEqualTo(0);
        assertThat(actualPageable.getPageSize()).isEqualTo(UserQuery.MAX_SIZE);
        Sort.Order fullNameOrder = actualPageable.getSort().getOrderFor("fullName");
        assertThat(fullNameOrder).isNotNull();
        assertThat(fullNameOrder.getDirection()).isEqualTo(Sort.Direction.ASC);
        assertThat(fullNameOrder.isIgnoreCase()).isTrue();
    }

    @Test
    void getUserReturnsUserOrThrowsNotFound() {
        UUID userId = UUID.randomUUID();
        User user = buildUser(userId, "user@example.com", Role.CREATOR, true);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));

        UserResponse response = userService.getUser(userId);
        assertThat(response.id()).isEqualTo(userId);
        assertThat(response.email()).isEqualTo("user@example.com");

        UUID missingId = UUID.randomUUID();
        when(userRepository.findById(missingId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> userService.getUser(missingId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void createUserVerifiedAccountSkipsVerificationEmail() {
        CreateUserRequest request = new CreateUserRequest(
                "  New.Creator@Example.com ",
                "TempPass123!",
                "  Ada Lovelace ",
                Role.CREATOR,
                true,
                true);
        when(userRepository.existsByEmailIgnoreCase("new.creator@example.com")).thenReturn(false);
        when(passwordEncoder.encode("TempPass123!")).thenReturn("encoded-hash");
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            saved.setId(UUID.randomUUID());
            saved.setCreatedAt(Instant.now());
            return saved;
        });

        UserResponse created = userService.createUser(request);

        assertThat(created.email()).isEqualTo("new.creator@example.com");
        assertThat(created.fullName()).isEqualTo("Ada Lovelace");
        assertThat(created.role()).isEqualTo(Role.CREATOR);
        assertThat(created.enabled()).isTrue();
        assertThat(created.emailVerified()).isTrue();
        assertThat(created.mustChangePassword()).isTrue();

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(userCaptor.capture());
        assertThat(userCaptor.getValue().getPasswordHash()).isEqualTo("encoded-hash");
        assertThat(userCaptor.getValue().getEmailVerifiedAt()).isNotNull();

        verifyNoInteractions(oneTimeTokenService, actionLinkBuilder, eventPublisher);
    }

    @Test
    void createUserUnverifiedAccountIssuesVerificationTokenAndPublishesEmailEvent() {
        UUID createdId = UUID.randomUUID();
        CreateUserRequest request = new CreateUserRequest(
                "pending@example.com",
                "TempPass123!",
                "Grace Hopper",
                Role.CANDIDATE,
                false,
                false);
        when(userRepository.existsByEmailIgnoreCase("pending@example.com")).thenReturn(false);
        when(passwordEncoder.encode("TempPass123!")).thenReturn("encoded-hash");
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            saved.setId(createdId);
            saved.setCreatedAt(Instant.now());
            return saved;
        });
        when(oneTimeTokenService.issue(
                TokenPurpose.EMAIL_VERIFICATION,
                createdId,
                "pending@example.com",
                Duration.ofHours(24)))
                .thenReturn("raw-verify-token");
        when(actionLinkBuilder.emailVerificationUrl("raw-verify-token"))
                .thenReturn("https://app.example.com/verify-email?token=raw-verify-token");

        UserResponse created = userService.createUser(request);

        assertThat(created.emailVerified()).isFalse();
        assertThat(created.mustChangePassword()).isFalse();

        ArgumentCaptor<SendEmailEvent> eventCaptor = ArgumentCaptor.forClass(SendEmailEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        assertThat(eventCaptor.getValue().recipient()).isEqualTo("pending@example.com");
        assertThat(eventCaptor.getValue().template())
                .isInstanceOfSatisfying(EmailTemplate.VerifyEmail.class, template -> {
                    assertThat(template.fullName()).isEqualTo("Grace Hopper");
                    assertThat(template.verificationUrl())
                            .isEqualTo("https://app.example.com/verify-email?token=raw-verify-token");
                    assertThat(template.expiresInMinutes()).isEqualTo(1440L);
                });
    }

    @Test
    void createUserThrowsConflictWhenEmailAlreadyExists() {
        CreateUserRequest request = new CreateUserRequest(
                "Duplicate@Example.com",
                "TempPass123!",
                "Duplicate User",
                Role.CANDIDATE,
                true,
                true);
        when(userRepository.existsByEmailIgnoreCase("duplicate@example.com")).thenReturn(true);

        assertThatThrownBy(() -> userService.createUser(request))
                .isInstanceOf(EmailAlreadyExistsException.class);

        verify(userRepository, never()).saveAndFlush(any());
        verifyNoInteractions(passwordEncoder, oneTimeTokenService, eventPublisher);
    }

    @Test
    void createUserThrowsConflictOnUniqueConstraintViolation() {
        CreateUserRequest request = new CreateUserRequest(
                "race@example.com",
                "TempPass123!",
                "Race User",
                Role.CANDIDATE,
                false,
                true);
        when(userRepository.existsByEmailIgnoreCase("race@example.com")).thenReturn(false);
        when(passwordEncoder.encode("TempPass123!")).thenReturn("encoded-hash");
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key"));

        assertThatThrownBy(() -> userService.createUser(request))
                .isInstanceOf(EmailAlreadyExistsException.class);

        verifyNoInteractions(oneTimeTokenService, actionLinkBuilder, eventPublisher);
    }

    @Test
    void updateUserUpdatesFieldsRevokesSessionsOnSensitiveChangesAndVerifiesEmail() {
        UUID adminId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        User target = buildUser(targetId, "old@example.com", Role.CANDIDATE, true);
        target.setEmailVerified(false);

        UpdateUserRequest request = new UpdateUserRequest(
                "  New.Email@Example.com ",
                "  Updated Name  ",
                Role.CREATOR,
                false,
                true,
                true,
                "NewPass123!");

        when(userRepository.findById(targetId)).thenReturn(Optional.of(target));
        when(userRepository.existsByEmailIgnoreCase("new.email@example.com")).thenReturn(false);
        when(passwordEncoder.encode("NewPass123!")).thenReturn("new-hash");
        when(userRepository.saveAndFlush(target)).thenReturn(target);

        UserResponse updated = userService.updateUser(targetId, request, adminId);

        assertThat(updated.email()).isEqualTo("new.email@example.com");
        assertThat(updated.fullName()).isEqualTo("Updated Name");
        assertThat(updated.role()).isEqualTo(Role.CREATOR);
        assertThat(updated.enabled()).isFalse();
        assertThat(updated.emailVerified()).isTrue();
        assertThat(updated.mustChangePassword()).isTrue();
        assertThat(target.getPasswordHash()).isEqualTo("new-hash");
        assertThat(target.getEmailVerifiedAt()).isNotNull();

        verify(refreshTokenService).revokeAllForUser(targetId);
        verify(oneTimeTokenService).revokeActive(TokenPurpose.EMAIL_VERIFICATION, targetId);
        verify(oneTimeTokenService).revokeActive(TokenPurpose.PASSWORD_RESET, targetId);
    }

    @Test
    void updateUserLeavesPasswordAndSessionsIntactWhenKeepingEmailAndEnabled() {
        UUID adminId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        User target = buildUser(targetId, "same@example.com", Role.CANDIDATE, true);
        target.setEmailVerified(true);
        target.setEmailVerifiedAt(Instant.now());

        UpdateUserRequest request = new UpdateUserRequest(
                "same@example.com",
                "Renamed User",
                Role.CREATOR,
                true,
                true,
                false,
                null);

        when(userRepository.findById(targetId)).thenReturn(Optional.of(target));
        when(userRepository.saveAndFlush(target)).thenReturn(target);

        UserResponse updated = userService.updateUser(targetId, request, adminId);

        assertThat(updated.fullName()).isEqualTo("Renamed User");
        assertThat(updated.role()).isEqualTo(Role.CREATOR);
        verifyNoInteractions(passwordEncoder, refreshTokenService);
    }

    @Test
    void updateUserRejectsSelfDuplicateEmailAndMissingUser() {
        UUID adminId = UUID.randomUUID();
        UpdateUserRequest validRequest = new UpdateUserRequest(
                "taken@example.com",
                "Name",
                Role.CANDIDATE,
                true,
                true,
                false,
                null);

        assertThatThrownBy(() -> userService.updateUser(adminId, validRequest, adminId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("own account details");

        UUID missingId = UUID.randomUUID();
        when(userRepository.findById(missingId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> userService.updateUser(missingId, validRequest, adminId))
                .isInstanceOf(ResourceNotFoundException.class);

        UUID targetId = UUID.randomUUID();
        User target = buildUser(targetId, "current@example.com", Role.CANDIDATE, true);
        when(userRepository.findById(targetId)).thenReturn(Optional.of(target));
        when(userRepository.existsByEmailIgnoreCase("taken@example.com")).thenReturn(true);

        assertThatThrownBy(() -> userService.updateUser(targetId, validRequest, adminId))
                .isInstanceOf(EmailAlreadyExistsException.class);

        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void deleteUserRevokesTokensAndDeletesEntity() {
        UUID adminId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        User target = buildUser(targetId, "delete@example.com", Role.CANDIDATE, true);
        when(userRepository.findById(targetId)).thenReturn(Optional.of(target));

        userService.deleteUser(targetId, adminId);

        verify(refreshTokenService).revokeAllForUser(targetId);
        verify(oneTimeTokenService).revokeActive(TokenPurpose.EMAIL_VERIFICATION, targetId);
        verify(oneTimeTokenService).revokeActive(TokenPurpose.PASSWORD_RESET, targetId);
        verify(userRepository).delete(target);
        verify(userRepository).flush();
    }

    @Test
    void deleteUserRejectsSelfDeletionAndMissingUser() {
        UUID adminId = UUID.randomUUID();
        assertThatThrownBy(() -> userService.deleteUser(adminId, adminId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("delete your own account");

        UUID missingId = UUID.randomUUID();
        when(userRepository.findById(missingId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> userService.deleteUser(missingId, adminId))
                .isInstanceOf(ResourceNotFoundException.class);

        verifyNoInteractions(refreshTokenService, oneTimeTokenService);
    }

    @Test
    void resendVerificationEmailIssuesTokenAndPublishesEventForPendingUser() {
        UUID targetId = UUID.randomUUID();
        User pendingUser = buildUser(targetId, "pending@example.com", Role.CANDIDATE, true);
        pendingUser.setEmailVerified(false);
        pendingUser.setFullName("Pending User");

        when(userRepository.findById(targetId)).thenReturn(Optional.of(pendingUser));
        when(oneTimeTokenService.issue(
                TokenPurpose.EMAIL_VERIFICATION,
                targetId,
                "pending@example.com",
                Duration.ofHours(24)))
                .thenReturn("fresh-token");
        when(actionLinkBuilder.emailVerificationUrl("fresh-token"))
                .thenReturn("https://app.example.com/verify-email?token=fresh-token");

        userService.resendVerificationEmail(targetId);

        ArgumentCaptor<SendEmailEvent> eventCaptor = ArgumentCaptor.forClass(SendEmailEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        assertThat(eventCaptor.getValue().recipient()).isEqualTo("pending@example.com");
    }

    @Test
    void resendVerificationEmailRejectsVerifiedOrMissingUser() {
        UUID targetId = UUID.randomUUID();
        User verifiedUser = buildUser(targetId, "verified@example.com", Role.CANDIDATE, true);
        verifiedUser.setEmailVerified(true);

        when(userRepository.findById(targetId)).thenReturn(Optional.of(verifiedUser));
        assertThatThrownBy(() -> userService.resendVerificationEmail(targetId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already verified");

        UUID missingId = UUID.randomUUID();
        when(userRepository.findById(missingId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> userService.resendVerificationEmail(missingId))
                .isInstanceOf(ResourceNotFoundException.class);

        verifyNoInteractions(oneTimeTokenService, actionLinkBuilder, eventPublisher);
    }

    @Test
    void bulkUpdateStatusUpdatesUsersRevokesRefreshTokensAndRejectsSelfOrMissing() {
        UUID adminId = UUID.randomUUID();
        UUID userAId = UUID.randomUUID();
        UUID userBId = UUID.randomUUID();
        User userA = buildUser(userAId, "a@example.com", Role.CANDIDATE, true);
        User userB = buildUser(userBId, "b@example.com", Role.CREATOR, true);

        assertThatThrownBy(() -> userService.bulkUpdateStatus(List.of(adminId, userAId), false, adminId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("own account status");

        when(userRepository.findAllById(List.of(userAId, userBId))).thenReturn(List.of(userA));
        assertThatThrownBy(() -> userService.bulkUpdateStatus(List.of(userAId, userBId), false, adminId))
                .isInstanceOf(ResourceNotFoundException.class);

        when(userRepository.findAllById(List.of(userAId, userBId))).thenReturn(List.of(userA, userB));
        BulkUserActionResponse response = userService.bulkUpdateStatus(
                List.of(userAId, userBId, userAId), false, adminId);

        assertThat(response.affectedCount()).isEqualTo(2);
        assertThat(userA.isEnabled()).isFalse();
        assertThat(userB.isEnabled()).isFalse();
        verify(userRepository).saveAllAndFlush(List.of(userA, userB));
        verify(refreshTokenService).revokeAllForUser(userAId);
        verify(refreshTokenService).revokeAllForUser(userBId);
    }

    @Test
    void bulkDeleteUsersRevokesTokensDeletesAllAndRejectsSelfOrMissing() {
        UUID adminId = UUID.randomUUID();
        UUID userAId = UUID.randomUUID();
        UUID userBId = UUID.randomUUID();
        User userA = buildUser(userAId, "a@example.com", Role.CANDIDATE, true);
        User userB = buildUser(userBId, "b@example.com", Role.CREATOR, true);

        assertThatThrownBy(() -> userService.bulkDeleteUsers(List.of(adminId), adminId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("delete your own account");

        when(userRepository.findAllById(List.of(userAId, userBId))).thenReturn(List.of(userA));
        assertThatThrownBy(() -> userService.bulkDeleteUsers(List.of(userAId, userBId), adminId))
                .isInstanceOf(ResourceNotFoundException.class);

        when(userRepository.findAllById(List.of(userAId, userBId))).thenReturn(List.of(userA, userB));
        BulkUserActionResponse response = userService.bulkDeleteUsers(List.of(userAId, userBId), adminId);

        assertThat(response.affectedCount()).isEqualTo(2);
        verify(refreshTokenService).revokeAllForUser(userAId);
        verify(refreshTokenService).revokeAllForUser(userBId);
        verify(oneTimeTokenService).revokeActive(TokenPurpose.EMAIL_VERIFICATION, userAId);
        verify(oneTimeTokenService).revokeActive(TokenPurpose.PASSWORD_RESET, userBId);
        verify(userRepository).deleteAll(List.of(userA, userB));
        verify(userRepository).flush();
    }

    @Test
    void updateRoleUpdatesTargetUserRole() {
        UUID adminId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        User target = buildUser(targetId, "user@example.com", Role.CANDIDATE, true);
        when(userRepository.findById(targetId)).thenReturn(Optional.of(target));
        when(userRepository.save(target)).thenReturn(target);

        UserResponse updated = userService.updateRole(targetId, Role.CREATOR, adminId);

        assertThat(updated.role()).isEqualTo(Role.CREATOR);
        verify(userRepository).save(target);
    }

    @Test
    void updateRoleRejectsAnySelfModification() {
        UUID adminId = UUID.randomUUID();

        assertThatThrownBy(() -> userService.updateRole(adminId, Role.CANDIDATE, adminId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("modify your own role");

        assertThatThrownBy(() -> userService.updateRole(adminId, Role.ADMIN, adminId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("modify your own role");

        verifyNoInteractions(userRepository);
    }

    @Test
    void updateRoleThrowsNotFoundWhenUserMissing() {
        UUID adminId = UUID.randomUUID();
        UUID missingId = UUID.randomUUID();
        when(userRepository.findById(missingId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.updateRole(missingId, Role.CREATOR, adminId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void updateStatusDisablingRevokesAllRefreshTokens() {
        UUID adminId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        User target = buildUser(targetId, "user@example.com", Role.CANDIDATE, true);
        when(userRepository.findById(targetId)).thenReturn(Optional.of(target));
        when(userRepository.save(target)).thenReturn(target);

        UserResponse updated = userService.updateStatus(targetId, false, adminId);

        assertThat(updated.enabled()).isFalse();
        verify(userRepository).save(target);
        verify(refreshTokenService).revokeAllForUser(eq(targetId));
    }

    @Test
    void updateStatusEnablingDoesNotRevokeTokens() {
        UUID adminId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        User target = buildUser(targetId, "user@example.com", Role.CANDIDATE, false);
        when(userRepository.findById(targetId)).thenReturn(Optional.of(target));
        when(userRepository.save(target)).thenReturn(target);

        UserResponse updated = userService.updateStatus(targetId, true, adminId);

        assertThat(updated.enabled()).isTrue();
        verify(refreshTokenService, never()).revokeAllForUser(any());
    }

    @Test
    void updateStatusRejectsAnySelfModification() {
        UUID adminId = UUID.randomUUID();

        assertThatThrownBy(() -> userService.updateStatus(adminId, false, adminId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("own account status");

        assertThatThrownBy(() -> userService.updateStatus(adminId, true, adminId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("own account status");

        verifyNoInteractions(userRepository, refreshTokenService);
    }

    @Test
    void updateStatusThrowsNotFoundWhenUserMissing() {
        UUID adminId = UUID.randomUUID();
        UUID missingId = UUID.randomUUID();
        when(userRepository.findById(missingId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.updateStatus(missingId, false, adminId))
                .isInstanceOf(ResourceNotFoundException.class);

        verifyNoInteractions(refreshTokenService);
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

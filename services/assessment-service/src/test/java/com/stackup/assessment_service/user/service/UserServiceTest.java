package com.stackup.assessment_service.user.service;

import com.stackup.assessment_service.auth.service.RefreshTokenService;
import com.stackup.assessment_service.common.exception.ResourceNotFoundException;
import com.stackup.assessment_service.user.dto.UserResponse;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import com.stackup.assessment_service.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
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

    @InjectMocks
    private UserService userService;

    @Test
    void listUsersMapsUsersInRepositoryOrder() {
        User first = buildUser(UUID.randomUUID(), "first@example.com", Role.ADMIN, true);
        User second = buildUser(UUID.randomUUID(), "second@example.com", Role.CANDIDATE, true);
        when(userRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(first, second));

        List<UserResponse> users = userService.listUsers();

        assertThat(users).hasSize(2);
        assertThat(users.get(0).email()).isEqualTo("first@example.com");
        assertThat(users.get(1).email()).isEqualTo("second@example.com");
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
    void updateRoleRejectsSelfDemotion() {
        UUID adminId = UUID.randomUUID();

        assertThatThrownBy(() -> userService.updateRole(adminId, Role.CANDIDATE, adminId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ADMIN");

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
        verify(refreshTokenService).revokeAllForUser(targetId);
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
    void updateStatusRejectsSelfDisable() {
        UUID adminId = UUID.randomUUID();

        assertThatThrownBy(() -> userService.updateStatus(adminId, false, adminId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("disable your own");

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

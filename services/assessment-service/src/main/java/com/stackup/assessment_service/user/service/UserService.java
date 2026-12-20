package com.stackup.assessment_service.user.service;

import com.stackup.assessment_service.auth.service.RefreshTokenService;
import com.stackup.assessment_service.common.exception.ResourceNotFoundException;
import com.stackup.assessment_service.user.dto.UserResponse;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import com.stackup.assessment_service.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final RefreshTokenService refreshTokenService;

    public UserService(UserRepository userRepository, RefreshTokenService refreshTokenService) {
        this.userRepository = userRepository;
        this.refreshTokenService = refreshTokenService;
    }

    @Transactional(readOnly = true)
    public List<UserResponse> listUsers() {
        return userRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(UserResponse::from)
                .toList();
    }

    @Transactional
    public UserResponse updateRole(UUID targetUserId, Role newRole, UUID actorUserId) {
        if (targetUserId.equals(actorUserId) && newRole != Role.ADMIN) {
            throw new IllegalArgumentException("You cannot remove your own ADMIN role");
        }

        User user = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        user.setRole(newRole);
        User saved = userRepository.save(user);
        return UserResponse.from(saved);
    }

    @Transactional
    public UserResponse updateStatus(UUID targetUserId, boolean enabled, UUID actorUserId) {
        if (targetUserId.equals(actorUserId) && !enabled) {
            throw new IllegalArgumentException("You cannot disable your own account");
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
}

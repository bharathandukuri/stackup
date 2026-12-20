package com.stackup.assessment_service.user.controller;

import com.stackup.assessment_service.common.ratelimit.annotation.RateLimit;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitAlgorithm;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitFailMode;
import com.stackup.assessment_service.common.ratelimit.resolver.UserOrIpKeyResolver;
import com.stackup.assessment_service.security.UserPrincipal;
import com.stackup.assessment_service.user.dto.UpdateRoleRequest;
import com.stackup.assessment_service.user.dto.UpdateStatusRequest;
import com.stackup.assessment_service.user.dto.UserResponse;
import com.stackup.assessment_service.user.service.UserService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/users")
@PreAuthorize("hasRole('ADMIN')")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    @RateLimit(
            name = "users-list",
            algorithm = RateLimitAlgorithm.TOKEN_BUCKET,
            limit = 30,
            window = 1,
            unit = ChronoUnit.MINUTES,
            refillTokens = 30,
            failMode = RateLimitFailMode.FAIL_OPEN,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<List<UserResponse>> listUsers() {
        return ResponseEntity.ok(userService.listUsers());
    }

    @PatchMapping("/{id}/role")
    @RateLimit(
            name = "users-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 20,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<UserResponse> updateRole(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateRoleRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(userService.updateRole(id, request.role(), principal.getId()));
    }

    @PatchMapping("/{id}/status")
    @RateLimit(
            name = "users-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 20,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<UserResponse> updateStatus(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateStatusRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(userService.updateStatus(id, request.enabled(), principal.getId()));
    }
}

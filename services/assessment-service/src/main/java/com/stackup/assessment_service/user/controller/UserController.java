package com.stackup.assessment_service.user.controller;

import com.stackup.assessment_service.auth.dto.MessageResponse;
import com.stackup.assessment_service.common.ratelimit.annotation.RateLimit;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitAlgorithm;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitFailMode;
import com.stackup.assessment_service.common.ratelimit.resolver.UserOrIpKeyResolver;
import com.stackup.assessment_service.security.UserPrincipal;
import com.stackup.assessment_service.user.dto.BulkUserActionResponse;
import com.stackup.assessment_service.user.dto.BulkUserIdsRequest;
import com.stackup.assessment_service.user.dto.BulkUserStatusRequest;
import com.stackup.assessment_service.user.dto.CreateUserRequest;
import com.stackup.assessment_service.user.dto.UpdateRoleRequest;
import com.stackup.assessment_service.user.dto.UpdateStatusRequest;
import com.stackup.assessment_service.user.dto.UpdateUserRequest;
import com.stackup.assessment_service.user.dto.UserPageResponse;
import com.stackup.assessment_service.user.dto.UserQuery;
import com.stackup.assessment_service.user.dto.UserResponse;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.service.UserService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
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
            limit = 60,
            window = 1,
            unit = ChronoUnit.MINUTES,
            refillTokens = 60,
            failMode = RateLimitFailMode.FAIL_OPEN,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<UserPageResponse> listUsers(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) List<Role> roles,
            @RequestParam(required = false) Boolean enabled,
            @RequestParam(required = false) Boolean emailVerified,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir) {
        UserQuery query = new UserQuery(page, size, search, roles, enabled, emailVerified, sortBy, sortDir);
        return ResponseEntity.ok(userService.listUsers(query));
    }

    @GetMapping("/{id}")
    @RateLimit(
            name = "users-list",
            algorithm = RateLimitAlgorithm.TOKEN_BUCKET,
            limit = 60,
            window = 1,
            unit = ChronoUnit.MINUTES,
            refillTokens = 60,
            failMode = RateLimitFailMode.FAIL_OPEN,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<UserResponse> getUser(@PathVariable UUID id) {
        return ResponseEntity.ok(userService.getUser(id));
    }

    @PostMapping
    @RateLimit(
            name = "users-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 20,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<UserResponse> createUser(@Valid @RequestBody CreateUserRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(userService.createUser(request));
    }

    @PutMapping("/{id}")
    @RateLimit(
            name = "users-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 20,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<UserResponse> updateUser(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateUserRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(userService.updateUser(id, request, principal.getId()));
    }

    @PostMapping("/{id}/resend-verification")
    @RateLimit(
            name = "users-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 20,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<MessageResponse> resendVerification(@PathVariable UUID id) {
        userService.resendVerificationEmail(id);
        return ResponseEntity.ok(new MessageResponse("Verification email queued for delivery."));
    }

    @PostMapping("/bulk/status")
    @RateLimit(
            name = "users-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 20,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<BulkUserActionResponse> bulkUpdateStatus(
            @Valid @RequestBody BulkUserStatusRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(userService.bulkUpdateStatus(
                request.ids(), request.enabled(), principal.getId()));
    }

    @PostMapping("/bulk/delete")
    @RateLimit(
            name = "users-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 20,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<BulkUserActionResponse> bulkDeleteUsers(
            @Valid @RequestBody BulkUserIdsRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(userService.bulkDeleteUsers(request.ids(), principal.getId()));
    }

    @DeleteMapping("/{id}")
    @RateLimit(
            name = "users-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 20,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<Void> deleteUser(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal principal) {
        userService.deleteUser(id, principal.getId());
        return ResponseEntity.noContent().build();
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

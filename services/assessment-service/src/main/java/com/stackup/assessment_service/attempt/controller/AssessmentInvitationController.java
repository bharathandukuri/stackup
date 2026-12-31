package com.stackup.assessment_service.attempt.controller;

import com.stackup.assessment_service.attempt.dto.AssessmentInvitationPageResponse;
import com.stackup.assessment_service.attempt.dto.AssessmentInvitationResponse;
import com.stackup.assessment_service.attempt.dto.BatchInviteResponse;
import com.stackup.assessment_service.attempt.dto.InviteCandidatesRequest;
import com.stackup.assessment_service.attempt.dto.ResendUnsentResponse;
import com.stackup.assessment_service.attempt.model.InvitationDeliveryStatus;
import com.stackup.assessment_service.attempt.repository.AssessmentInvitationRepositoryCustom.InvitationActiveFilter;
import com.stackup.assessment_service.attempt.service.AssessmentInvitationService;
import com.stackup.assessment_service.common.ratelimit.annotation.RateLimit;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitAlgorithm;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitFailMode;
import com.stackup.assessment_service.common.ratelimit.resolver.UserOrIpKeyResolver;
import com.stackup.assessment_service.security.UserPrincipal;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.temporal.ChronoUnit;
import java.util.UUID;

@RestController
@RequestMapping("/assessments/{assessmentId}/invitations")
@PreAuthorize("hasRole('ADMIN')")
public class AssessmentInvitationController {

    private final AssessmentInvitationService invitationService;

    public AssessmentInvitationController(AssessmentInvitationService invitationService) {
        this.invitationService = invitationService;
    }

    @GetMapping
    @RateLimit(
            name = "assessments-read",
            algorithm = RateLimitAlgorithm.TOKEN_BUCKET,
            limit = 60,
            window = 1,
            unit = ChronoUnit.MINUTES,
            refillTokens = 60,
            failMode = RateLimitFailMode.FAIL_OPEN,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<AssessmentInvitationPageResponse> listInvitations(
            @PathVariable UUID assessmentId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false, defaultValue = "ALL") InvitationActiveFilter status,
            @RequestParam(required = false) InvitationDeliveryStatus deliveryStatus,
            @RequestParam(required = false) String search) {
        return ResponseEntity.ok(invitationService.listInvitations(
                assessmentId, page, size, status, deliveryStatus, search));
    }

    @PostMapping
    @RateLimit(
            name = "assessments-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 30,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<BatchInviteResponse> inviteCandidates(
            @PathVariable UUID assessmentId,
            @Valid @RequestBody InviteCandidatesRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(invitationService.inviteCandidates(assessmentId, request.emails(), principal.getId()));
    }

    @PostMapping("/resend-unsent")
    @RateLimit(
            name = "assessments-resend-unsent",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 5,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<ResendUnsentResponse> resendAllUnsent(@PathVariable UUID assessmentId) {
        return ResponseEntity.ok(invitationService.resendAllUnsent(assessmentId));
    }

    @PostMapping("/{invitationId}/resend")
    @RateLimit(
            name = "assessments-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 30,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<AssessmentInvitationResponse> resendInvitation(
            @PathVariable UUID assessmentId,
            @PathVariable UUID invitationId) {
        return ResponseEntity.ok(invitationService.resendInvitation(assessmentId, invitationId));
    }

    @DeleteMapping("/{invitationId}")
    @RateLimit(
            name = "assessments-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 30,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<Void> revokeInvitation(
            @PathVariable UUID assessmentId,
            @PathVariable UUID invitationId,
            @AuthenticationPrincipal UserPrincipal principal) {
        invitationService.revokeInvitation(assessmentId, invitationId, principal.getId());
        return ResponseEntity.noContent().build();
    }
}

package com.stackup.assessment_service.attempt.controller;

import com.stackup.assessment_service.assessment.dto.AssessmentActionRequest;
import com.stackup.assessment_service.attempt.dto.AdminAttemptActionResult;
import com.stackup.assessment_service.attempt.dto.AdminAttemptPageResponse;
import com.stackup.assessment_service.attempt.dto.RemoveCandidateRequest;
import com.stackup.assessment_service.attempt.dto.StopAssessmentResult;
import com.stackup.assessment_service.attempt.model.AttemptStatus;
import com.stackup.assessment_service.attempt.service.AttemptService;
import com.stackup.assessment_service.common.ratelimit.annotation.RateLimit;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitAlgorithm;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitFailMode;
import com.stackup.assessment_service.common.ratelimit.resolver.UserKeyResolver;
import com.stackup.assessment_service.security.UserPrincipal;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
@RequestMapping("/assessments/{assessmentId}")
@PreAuthorize("hasRole('ADMIN')")
public class AssessmentAttemptAdminController {

    private final AttemptService attemptService;

    public AssessmentAttemptAdminController(AttemptService attemptService) {
        this.attemptService = attemptService;
    }

    @PostMapping("/stop")
    @RateLimit(
            name = "assessments-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 30,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserKeyResolver.class)
    public ResponseEntity<StopAssessmentResult> stopAssessment(
            @PathVariable UUID assessmentId,
            @Valid @RequestBody AssessmentActionRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(
                attemptService.stopAssessment(assessmentId, principal.getId(), request.lockVersion()));
    }

    @GetMapping("/attempts")
    @RateLimit(
            name = "assessments-read",
            algorithm = RateLimitAlgorithm.TOKEN_BUCKET,
            limit = 60,
            window = 1,
            unit = ChronoUnit.MINUTES,
            refillTokens = 60,
            failMode = RateLimitFailMode.FAIL_OPEN,
            keyResolver = UserKeyResolver.class)
    public ResponseEntity<AdminAttemptPageResponse> listAssessmentAttempts(
            @PathVariable UUID assessmentId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) AttemptStatus status,
            @RequestParam(required = false) String search) {
        return ResponseEntity.ok(
                attemptService.listAssessmentAttempts(assessmentId, page, size, status, search));
    }

    @PostMapping("/attempts/{attemptId}/remove")
    @RateLimit(
            name = "assessments-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 30,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserKeyResolver.class)
    public ResponseEntity<AdminAttemptActionResult> removeCandidate(
            @PathVariable UUID assessmentId,
            @PathVariable UUID attemptId,
            @Valid @RequestBody RemoveCandidateRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(
                attemptService.removeCandidate(assessmentId, attemptId, principal.getId(), request.reason()));
    }

    @PostMapping("/attempts/{attemptId}/reset")
    @RateLimit(
            name = "assessments-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 30,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserKeyResolver.class)
    public ResponseEntity<AdminAttemptActionResult> resetAttempt(
            @PathVariable UUID assessmentId,
            @PathVariable UUID attemptId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(
                attemptService.resetAttempt(assessmentId, attemptId, principal.getId()));
    }
}

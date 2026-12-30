package com.stackup.assessment_service.attempt.controller;

import com.stackup.assessment_service.attempt.dto.AttemptPreflightResponse;
import com.stackup.assessment_service.attempt.dto.CandidateAssessmentPageResponse;
import com.stackup.assessment_service.attempt.service.CandidateAttemptReadService;
import com.stackup.assessment_service.common.ratelimit.annotation.RateLimit;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitAlgorithm;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitFailMode;
import com.stackup.assessment_service.common.ratelimit.resolver.UserOrIpKeyResolver;
import com.stackup.assessment_service.security.UserPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.temporal.ChronoUnit;
import java.util.UUID;

@RestController
@RequestMapping("/attempts")
@PreAuthorize("isAuthenticated() and !hasRole('ADMIN')")
public class AttemptController {

    private final CandidateAttemptReadService candidateAttemptReadService;

    public AttemptController(CandidateAttemptReadService candidateAttemptReadService) {
        this.candidateAttemptReadService = candidateAttemptReadService;
    }

    @GetMapping
    @RateLimit(
            name = "attempts-read",
            algorithm = RateLimitAlgorithm.TOKEN_BUCKET,
            limit = 60,
            window = 1,
            unit = ChronoUnit.MINUTES,
            refillTokens = 60,
            failMode = RateLimitFailMode.FAIL_OPEN,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<CandidateAssessmentPageResponse> listInvitedAssessments(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(
                candidateAttemptReadService.listInvitedAssessments(principal.getId(), page, size));
    }

    @GetMapping("/assessments/{assessmentId}/preflight")
    @RateLimit(
            name = "attempts-read",
            algorithm = RateLimitAlgorithm.TOKEN_BUCKET,
            limit = 60,
            window = 1,
            unit = ChronoUnit.MINUTES,
            refillTokens = 60,
            failMode = RateLimitFailMode.FAIL_OPEN,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<AttemptPreflightResponse> getPreflight(
            @PathVariable UUID assessmentId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(
                candidateAttemptReadService.getPreflight(principal.getId(), assessmentId));
    }
}

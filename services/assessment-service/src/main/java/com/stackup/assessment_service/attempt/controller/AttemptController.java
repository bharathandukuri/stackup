package com.stackup.assessment_service.attempt.controller;

import com.stackup.assessment_service.attempt.dto.AttemptPreflightResponse;
import com.stackup.assessment_service.attempt.dto.AttemptReviewResponse;
import com.stackup.assessment_service.attempt.dto.AttemptSessionResponse;
import com.stackup.assessment_service.attempt.dto.AttemptStatusResponse;
import com.stackup.assessment_service.attempt.dto.AttemptSubmitResponse;
import com.stackup.assessment_service.attempt.dto.CandidateAssessmentPageResponse;
import com.stackup.assessment_service.attempt.dto.SaveAnswerRequest;
import com.stackup.assessment_service.attempt.dto.SaveAnswerResult;
import com.stackup.assessment_service.attempt.dto.StartAttemptRequest;
import com.stackup.assessment_service.attempt.dto.SubmitAttemptRequest;
import com.stackup.assessment_service.attempt.service.AttemptService;
import com.stackup.assessment_service.attempt.service.CandidateAttemptReadService;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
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
    private final AttemptService attemptService;

    public AttemptController(
            CandidateAttemptReadService candidateAttemptReadService,
            AttemptService attemptService) {
        this.candidateAttemptReadService = candidateAttemptReadService;
        this.attemptService = attemptService;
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
            keyResolver = UserKeyResolver.class)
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
            keyResolver = UserKeyResolver.class)
    public ResponseEntity<AttemptPreflightResponse> getPreflight(
            @PathVariable UUID assessmentId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(
                candidateAttemptReadService.getPreflight(principal.getId(), assessmentId));
    }

    @PostMapping
    @RateLimit(
            name = "attempts-start",
            algorithm = RateLimitAlgorithm.TOKEN_BUCKET,
            limit = 30,
            window = 1,
            unit = ChronoUnit.MINUTES,
            refillTokens = 30,
            failMode = RateLimitFailMode.FAIL_OPEN,
            keyResolver = UserKeyResolver.class)
    public ResponseEntity<AttemptSessionResponse> startAttempt(
            @Valid @RequestBody StartAttemptRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(attemptService.startAttempt(principal.getId(), request.assessmentId()));
    }

    @PostMapping("/{attemptId}/resume")
    @RateLimit(
            name = "attempts-start",
            algorithm = RateLimitAlgorithm.TOKEN_BUCKET,
            limit = 30,
            window = 1,
            unit = ChronoUnit.MINUTES,
            refillTokens = 30,
            failMode = RateLimitFailMode.FAIL_OPEN,
            keyResolver = UserKeyResolver.class)
    public ResponseEntity<AttemptSessionResponse> resumeAttempt(
            @PathVariable UUID attemptId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(attemptService.resumeAttempt(principal.getId(), attemptId));
    }

    @GetMapping("/{attemptId}")
    @RateLimit(
            name = "attempts-read",
            algorithm = RateLimitAlgorithm.TOKEN_BUCKET,
            limit = 60,
            window = 1,
            unit = ChronoUnit.MINUTES,
            refillTokens = 60,
            failMode = RateLimitFailMode.FAIL_OPEN,
            keyResolver = UserKeyResolver.class)
    public ResponseEntity<AttemptStatusResponse> getAttemptStatus(
            @PathVariable UUID attemptId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(candidateAttemptReadService.getAttemptStatus(principal.getId(), attemptId));
    }

    @PutMapping("/{attemptId}/answers/{questionSnapshotId}")
    @RateLimit(
            name = "attempts-save-answer",
            algorithm = RateLimitAlgorithm.TOKEN_BUCKET,
            limit = 240,
            window = 1,
            unit = ChronoUnit.MINUTES,
            refillTokens = 240,
            failMode = RateLimitFailMode.FAIL_OPEN,
            keyResolver = UserKeyResolver.class)
    public ResponseEntity<SaveAnswerResult> saveAnswer(
            @PathVariable UUID attemptId,
            @PathVariable UUID questionSnapshotId,
            @Valid @RequestBody SaveAnswerRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(attemptService.saveAnswer(
                principal.getId(),
                attemptId,
                questionSnapshotId,
                request.sessionId(),
                request.clientSeq(),
                request.questionType(),
                request.answerPayload()));
    }

    @PostMapping("/{attemptId}/submit")
    @RateLimit(
            name = "attempts-submit",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 20,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_OPEN,
            keyResolver = UserKeyResolver.class)
    public ResponseEntity<AttemptSubmitResponse> submitAttempt(
            @PathVariable UUID attemptId,
            @Valid @RequestBody SubmitAttemptRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(
                attemptService.submitAttempt(principal.getId(), attemptId, request.sessionId()));
    }

    @GetMapping("/{attemptId}/review")
    @RateLimit(
            name = "attempts-read",
            algorithm = RateLimitAlgorithm.TOKEN_BUCKET,
            limit = 60,
            window = 1,
            unit = ChronoUnit.MINUTES,
            refillTokens = 60,
            failMode = RateLimitFailMode.FAIL_OPEN,
            keyResolver = UserKeyResolver.class)
    public ResponseEntity<AttemptReviewResponse> getAttemptReview(
            @PathVariable UUID attemptId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(candidateAttemptReadService.getAttemptReview(principal.getId(), attemptId));
    }
}

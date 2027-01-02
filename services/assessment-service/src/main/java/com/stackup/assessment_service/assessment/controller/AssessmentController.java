package com.stackup.assessment_service.assessment.controller;

import com.stackup.assessment_service.assessment.dto.AssessmentActionRequest;
import com.stackup.assessment_service.assessment.dto.AssessmentPageResponse;
import com.stackup.assessment_service.assessment.dto.AssessmentResponse;
import com.stackup.assessment_service.assessment.dto.CreateAssessmentRequest;
import com.stackup.assessment_service.assessment.dto.ReplaceAssessmentQuestionsRequest;
import com.stackup.assessment_service.assessment.dto.UpdateAssessmentRequest;
import com.stackup.assessment_service.assessment.model.AssessmentStatus;
import com.stackup.assessment_service.assessment.model.AssessmentWindowState;
import com.stackup.assessment_service.assessment.service.AssessmentService;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.temporal.ChronoUnit;
import java.util.UUID;

@RestController
@RequestMapping("/assessments")
@PreAuthorize("hasRole('ADMIN')")
public class AssessmentController {

    private final AssessmentService assessmentService;

    public AssessmentController(AssessmentService assessmentService) {
        this.assessmentService = assessmentService;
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
    public ResponseEntity<AssessmentPageResponse> listAssessments(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) AssessmentStatus status,
            @RequestParam(required = false) AssessmentWindowState windowState,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir) {
        return ResponseEntity.ok(
                assessmentService.listAssessments(page, size, status, windowState, search, sortBy, sortDir));
    }

    @GetMapping("/{id}")
    @RateLimit(
            name = "assessments-read",
            algorithm = RateLimitAlgorithm.TOKEN_BUCKET,
            limit = 60,
            window = 1,
            unit = ChronoUnit.MINUTES,
            refillTokens = 60,
            failMode = RateLimitFailMode.FAIL_OPEN,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<AssessmentResponse> getAssessment(@PathVariable UUID id) {
        return ResponseEntity.ok(assessmentService.getAssessment(id));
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
    public ResponseEntity<AssessmentResponse> createAssessment(
            @Valid @RequestBody CreateAssessmentRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(assessmentService.createAssessment(request, principal.getId()));
    }

    @PutMapping("/{id}")
    @RateLimit(
            name = "assessments-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 30,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<AssessmentResponse> updateAssessment(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateAssessmentRequest request) {
        return ResponseEntity.ok(assessmentService.updateAssessment(id, request));
    }

    @PutMapping("/{id}/questions")
    @RateLimit(
            name = "assessments-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 30,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<AssessmentResponse> replaceQuestions(
            @PathVariable UUID id,
            @Valid @RequestBody ReplaceAssessmentQuestionsRequest request) {
        return ResponseEntity.ok(assessmentService.replaceQuestions(id, request));
    }

    @PostMapping("/{id}/publish")
    @RateLimit(
            name = "assessments-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 30,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<AssessmentResponse> publishAssessment(
            @PathVariable UUID id,
            @Valid @RequestBody AssessmentActionRequest request) {
        return ResponseEntity.ok(assessmentService.publishAssessment(id, request));
    }

    @PostMapping("/{id}/unpublish")
    @RateLimit(
            name = "assessments-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 30,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<AssessmentResponse> unpublishAssessment(
            @PathVariable UUID id,
            @Valid @RequestBody AssessmentActionRequest request) {
        return ResponseEntity.ok(assessmentService.unpublishAssessment(id, request));
    }

    @PostMapping("/{id}/archive")
    @RateLimit(
            name = "assessments-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 30,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<AssessmentResponse> archiveAssessment(
            @PathVariable UUID id,
            @Valid @RequestBody AssessmentActionRequest request) {
        return ResponseEntity.ok(assessmentService.archiveAssessment(id, request));
    }

    @PostMapping("/{id}/release-results")
    @RateLimit(
            name = "assessments-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 30,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<AssessmentResponse> releaseResultsNow(
            @PathVariable UUID id,
            @Valid @RequestBody AssessmentActionRequest request) {
        return ResponseEntity.ok(assessmentService.releaseResultsNow(id, request));
    }

    @DeleteMapping("/{id}")
    @RateLimit(
            name = "assessments-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 30,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<Void> deleteAssessment(@PathVariable UUID id) {
        assessmentService.deleteAssessment(id);
        return ResponseEntity.noContent().build();
    }
}

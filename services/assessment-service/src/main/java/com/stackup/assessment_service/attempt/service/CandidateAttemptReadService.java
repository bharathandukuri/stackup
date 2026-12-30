package com.stackup.assessment_service.attempt.service;

import com.stackup.assessment_service.assessment.model.AssessmentStatus;
import com.stackup.assessment_service.assessment.model.AssessmentWindowState;
import com.stackup.assessment_service.assessment.repository.AssessmentRepository;
import com.stackup.assessment_service.attempt.dto.AttemptPreflightResponse;
import com.stackup.assessment_service.attempt.dto.CandidateAssessmentPageResponse;
import com.stackup.assessment_service.attempt.dto.CandidateAssessmentSummaryResponse;
import com.stackup.assessment_service.attempt.repository.AssessmentInvitationRepository;
import com.stackup.assessment_service.attempt.repository.AssessmentInvitationRepositoryCustom.CandidateInvitationRow;
import com.stackup.assessment_service.attempt.repository.AssessmentInvitationRepositoryCustom.CandidatePreflightRow;
import com.stackup.assessment_service.auth.exception.EmailNotVerifiedException;
import com.stackup.assessment_service.common.exception.ResourceNotFoundException;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import com.stackup.assessment_service.user.repository.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class CandidateAttemptReadService {

    private static final int MAX_PAGE_SIZE = 50;

    private final UserRepository userRepository;
    private final AssessmentRepository assessmentRepository;
    private final AssessmentInvitationRepository invitationRepository;
    private final InvitationAttemptLookup attemptLookup;

    public CandidateAttemptReadService(
            UserRepository userRepository,
            AssessmentRepository assessmentRepository,
            AssessmentInvitationRepository invitationRepository,
            InvitationAttemptLookup attemptLookup) {
        this.userRepository = userRepository;
        this.assessmentRepository = assessmentRepository;
        this.invitationRepository = invitationRepository;
        this.attemptLookup = attemptLookup;
    }

    @Transactional(readOnly = true)
    public CandidateAssessmentPageResponse listInvitedAssessments(UUID userId, int page, int size) {
        User user = loadVerifiedNonAdminUser(userId);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);

        Page<CandidateInvitationRow> result = invitationRepository.findCandidateInvitationsPage(
                user.getEmail(),
                PageRequest.of(safePage, safeSize));

        Instant now = Instant.now();
        List<CandidateAssessmentSummaryResponse> items = result.getContent().stream()
                .map(row -> {
                    AssessmentWindowState windowState = AssessmentWindowState.compute(
                            row.startsAt(), row.endsAt(), now);
                    boolean stopped = attemptLookup.isStopped(row.assessmentId());
                    boolean canStart = !stopped && windowState == AssessmentWindowState.LIVE;
                    return new CandidateAssessmentSummaryResponse(
                            row.assessmentId(),
                            row.title(),
                            row.description(),
                            row.durationMinutes(),
                            row.startsAt(),
                            row.endsAt(),
                            windowState,
                            row.invitedAt(),
                            null,
                            null,
                            canStart,
                            false);
                })
                .toList();

        return new CandidateAssessmentPageResponse(
                items,
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages(),
                result.hasNext(),
                result.hasPrevious());
    }

    @Transactional(readOnly = true)
    public AttemptPreflightResponse getPreflight(UUID userId, UUID assessmentId) {
        User user = loadVerifiedNonAdminUser(userId);
        if (!assessmentRepository.existsByIdAndStatus(assessmentId, AssessmentStatus.PUBLISHED)) {
            throw new ResourceNotFoundException("Assessment not found");
        }

        CandidatePreflightRow row = invitationRepository.findCandidatePreflight(assessmentId, user.getEmail())
                .orElseThrow(() -> new AccessDeniedException(
                        "You do not have an active invitation for this assessment"));

        Instant now = Instant.now();
        AssessmentWindowState windowState = AssessmentWindowState.compute(row.startsAt(), row.endsAt(), now);
        boolean stopped = attemptLookup.isStopped(row.assessmentId());
        boolean canStart = !stopped && windowState == AssessmentWindowState.LIVE;

        return new AttemptPreflightResponse(
                row.assessmentId(),
                row.title(),
                row.description(),
                row.instructionsMarkdown(),
                row.durationMinutes(),
                row.startsAt(),
                row.endsAt(),
                windowState,
                row.questionCount(),
                row.totalMarks(),
                null,
                null,
                canStart,
                false);
    }

    private User loadVerifiedNonAdminUser(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (user.getRole() == Role.ADMIN) {
            throw new AccessDeniedException("Administrators cannot take candidate assessments");
        }
        if (!user.isEmailVerified()) {
            throw new EmailNotVerifiedException("Verify your email address before accessing assessments");
        }
        return user;
    }
}

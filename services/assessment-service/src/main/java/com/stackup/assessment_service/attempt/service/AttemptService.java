package com.stackup.assessment_service.attempt.service;

import com.stackup.assessment_service.assessment.model.Assessment;
import com.stackup.assessment_service.assessment.model.AssessmentQuestionSnapshot;
import com.stackup.assessment_service.assessment.model.AssessmentStatus;
import com.stackup.assessment_service.assessment.repository.AssessmentQuestionSnapshotRepository;
import com.stackup.assessment_service.assessment.repository.AssessmentRepository;
import com.stackup.assessment_service.attempt.dto.AdminAttemptActionResult;
import com.stackup.assessment_service.attempt.dto.AdminAttemptFilterStatus;
import com.stackup.assessment_service.attempt.dto.AdminAttemptPageResponse;
import com.stackup.assessment_service.attempt.dto.AdminAttemptSummaryResponse;
import com.stackup.assessment_service.attempt.dto.AttemptSessionResponse;
import com.stackup.assessment_service.attempt.dto.AttemptSessionResponse.SavedAnswerItem;
import com.stackup.assessment_service.attempt.dto.AttemptSubmitResponse;
import com.stackup.assessment_service.attempt.dto.SanitizedAssessmentPaper;
import com.stackup.assessment_service.attempt.dto.SaveAnswerResult;
import com.stackup.assessment_service.attempt.dto.StopAssessmentResult;
import com.stackup.assessment_service.attempt.model.AssessmentStopMarker;
import com.stackup.assessment_service.attempt.model.Attempt;
import com.stackup.assessment_service.attempt.model.AttemptAnswer;
import com.stackup.assessment_service.attempt.model.AttemptStatus;
import com.stackup.assessment_service.attempt.model.QuestionType;
import com.stackup.assessment_service.attempt.repository.AssessmentInvitationRepository;
import com.stackup.assessment_service.attempt.repository.AssessmentStopMarkerRepository;
import com.stackup.assessment_service.attempt.repository.AttemptAnswerRepository;
import com.stackup.assessment_service.attempt.repository.AttemptAnswerRepositoryCustom.UpsertAnswerOutcome;
import com.stackup.assessment_service.attempt.repository.AttemptRepository;
import com.stackup.assessment_service.attempt.service.AttemptScoringService.AttemptScoreSummary;
import com.stackup.assessment_service.auth.exception.EmailNotVerifiedException;
import com.stackup.assessment_service.common.exception.ConflictException;
import com.stackup.assessment_service.common.exception.ErrorCode;
import com.stackup.assessment_service.common.exception.ResourceNotFoundException;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import com.stackup.assessment_service.user.repository.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

@Service
public class AttemptService {

    public static final Duration SAVE_GRACE_PERIOD = Duration.ofSeconds(5);

    private final UserRepository userRepository;
    private final AssessmentRepository assessmentRepository;
    private final AssessmentInvitationRepository invitationRepository;
    private final AssessmentStopMarkerRepository stopMarkerRepository;
    private final AssessmentQuestionSnapshotRepository snapshotRepository;
    private final AttemptRepository attemptRepository;
    private final AttemptAnswerRepository attemptAnswerRepository;
    private final AttemptScoringService scoringService;
    private final AssessmentPaperCacheService paperCacheService;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    public AttemptService(
            UserRepository userRepository,
            AssessmentRepository assessmentRepository,
            AssessmentInvitationRepository invitationRepository,
            AssessmentStopMarkerRepository stopMarkerRepository,
            AssessmentQuestionSnapshotRepository snapshotRepository,
            AttemptRepository attemptRepository,
            AttemptAnswerRepository attemptAnswerRepository,
            AttemptScoringService scoringService,
            AssessmentPaperCacheService paperCacheService,
            ObjectMapper objectMapper,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.userRepository = userRepository;
        this.assessmentRepository = assessmentRepository;
        this.invitationRepository = invitationRepository;
        this.stopMarkerRepository = stopMarkerRepository;
        this.snapshotRepository = snapshotRepository;
        this.attemptRepository = attemptRepository;
        this.attemptAnswerRepository = attemptAnswerRepository;
        this.scoringService = scoringService;
        this.paperCacheService = paperCacheService;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public AttemptSessionResponse startAttempt(UUID userId, UUID assessmentId) {
        User user = loadVerifiedNonAdminUser(userId);
        if (stopMarkerRepository.existsById(assessmentId)) {
            throw new ConflictException(ErrorCode.ASSESSMENT_STOPPED, "This assessment has been stopped");
        }
        try {
            return executeStartInTx(user, assessmentId);
        } catch (DataIntegrityViolationException ex) {
            // Concurrent double-click lost the insert race on uq_attempts_active_per_user -> retry as takeover.
            return executeStartInTx(user, assessmentId);
        }
    }

    private AttemptSessionResponse executeStartInTx(User user, UUID assessmentId) {
        TxOutcome<AttemptSessionData> outcome = transactionTemplate.execute(status -> {
            Assessment assessment = assessmentRepository.findByIdForShare(assessmentId)
                    .orElseThrow(() -> new ResourceNotFoundException("Assessment not found"));
            if (assessment.getStatus() != AssessmentStatus.PUBLISHED) {
                throw new ResourceNotFoundException("Assessment not found");
            }
            if (assessment.getStoppedAt() != null) {
                throw new ConflictException(ErrorCode.ASSESSMENT_STOPPED, "This assessment has been stopped");
            }

            String normalizedEmail = user.getEmail().trim().toLowerCase(Locale.ROOT);
            if (!invitationRepository.existsActiveByAssessmentIdAndLowerEmail(assessmentId, normalizedEmail)) {
                throw new AccessDeniedException("You do not have an active invitation for this assessment");
            }

            Instant now = clock.instant();
            if (assessment.getStartsAt() == null
                    || assessment.getEndsAt() == null
                    || now.isBefore(assessment.getStartsAt())
                    || !now.isBefore(assessment.getEndsAt())) {
                throw new ConflictException(ErrorCode.ASSESSMENT_NOT_LIVE, "This assessment is not currently live");
            }

            Attempt existing = attemptRepository
                    .findActiveByAssessmentIdAndUserIdForUpdate(assessmentId, user.getId())
                    .orElse(null);

            Attempt attempt;
            if (existing == null) {
                int nextNumber = attemptRepository.nextAttemptNumber(assessmentId, user.getId());
                Instant byDuration = now.plus(Duration.ofMinutes(assessment.getDurationMinutes()));
                Instant deadlineAt = assessment.getEndsAt().isBefore(byDuration)
                        ? assessment.getEndsAt()
                        : byDuration;

                attempt = new Attempt();
                attempt.setAssessmentId(assessmentId);
                attempt.setUserId(user.getId());
                attempt.setCandidateEmail(normalizedEmail);
                attempt.setAttemptNumber(nextNumber);
                attempt.setStatus(AttemptStatus.IN_PROGRESS);
                attempt.setStartedAt(now);
                attempt.setDeadlineAt(deadlineAt);
                attempt.setActiveSessionId(UUID.randomUUID());
                attempt.setSessionEpoch(1L);
                attempt = attemptRepository.saveAndFlush(attempt);
            } else {
                switch (existing.getStatus()) {
                    case TERMINATED -> throw new ConflictException(
                            ErrorCode.ATTEMPT_TERMINATED,
                            "Your attempt was terminated by an administrator");
                    case SUBMITTED, STOPPED -> throw new ConflictException(
                            ErrorCode.ATTEMPT_ALREADY_FINALIZED,
                            "Your attempt has already been finalized");
                    case EXPIRED -> throw new ConflictException(
                            ErrorCode.ATTEMPT_EXPIRED,
                            "Your attempt has expired");
                    case RESET -> throw new IllegalStateException("Unexpected RESET row in active query");
                    case IN_PROGRESS -> {
                        if (isPastGraceDeadline(now, existing.getDeadlineAt())) {
                            finalizeAsExpired(existing, now);
                            return TxOutcome.expiredOutcome();
                        }
                        existing.setActiveSessionId(UUID.randomUUID());
                        existing.setSessionEpoch(existing.getSessionEpoch() + 1L);
                        attempt = attemptRepository.saveAndFlush(existing);
                    }
                    default -> throw new IllegalStateException("Unhandled attempt status: " + existing.getStatus());
                }
            }

            List<SavedAnswerItem> answers = loadSavedAnswers(attempt.getId());
            return TxOutcome.ok(new AttemptSessionData(assessment, attempt, answers));
        });

        if (outcome == null || outcome.expired()) {
            throw new ConflictException(ErrorCode.ATTEMPT_EXPIRED, "Attempt deadline has expired");
        }
        return buildSessionResponse(outcome.value());
    }

    public AttemptSessionResponse resumeAttempt(UUID userId, UUID attemptId) {
        loadVerifiedNonAdminUser(userId);
        UUID assessmentId = attemptRepository.findAssessmentIdById(attemptId)
                .orElseThrow(() -> new ResourceNotFoundException("Attempt not found"));
        if (stopMarkerRepository.existsById(assessmentId)) {
            throw new ConflictException(ErrorCode.ASSESSMENT_STOPPED, "This assessment has been stopped");
        }

        TxOutcome<AttemptSessionData> outcome = transactionTemplate.execute(status -> {
            Assessment assessment = assessmentRepository.findByIdForShare(assessmentId)
                    .orElseThrow(() -> new ResourceNotFoundException("Assessment not found"));
            if (assessment.getStatus() != AssessmentStatus.PUBLISHED) {
                throw new ResourceNotFoundException("Assessment not found");
            }
            if (assessment.getStoppedAt() != null) {
                throw new ConflictException(ErrorCode.ASSESSMENT_STOPPED, "This assessment has been stopped");
            }

            Attempt attempt = attemptRepository.findByIdForUpdate(attemptId)
                    .orElseThrow(() -> new ResourceNotFoundException("Attempt not found"));
            if (!attempt.getUserId().equals(userId)) {
                throw new ResourceNotFoundException("Attempt not found");
            }

            switch (attempt.getStatus()) {
                case TERMINATED -> throw new ConflictException(
                        ErrorCode.ATTEMPT_TERMINATED,
                        "Your attempt was terminated by an administrator");
                case SUBMITTED, STOPPED, RESET -> throw new ConflictException(
                        ErrorCode.ATTEMPT_ALREADY_FINALIZED,
                        "Your attempt has already been finalized");
                case EXPIRED -> throw new ConflictException(
                        ErrorCode.ATTEMPT_EXPIRED,
                        "Your attempt has expired");
                case IN_PROGRESS -> {
                    Instant now = clock.instant();
                    if (isPastGraceDeadline(now, attempt.getDeadlineAt())) {
                        finalizeAsExpired(attempt, now);
                        return TxOutcome.expiredOutcome();
                    }
                    attempt.setActiveSessionId(UUID.randomUUID());
                    attempt.setSessionEpoch(attempt.getSessionEpoch() + 1L);
                    attempt = attemptRepository.saveAndFlush(attempt);
                }
            }

            List<SavedAnswerItem> answers = loadSavedAnswers(attempt.getId());
            return TxOutcome.ok(new AttemptSessionData(assessment, attempt, answers));
        });

        if (outcome == null || outcome.expired()) {
            throw new ConflictException(ErrorCode.ATTEMPT_EXPIRED, "Attempt deadline has expired");
        }
        return buildSessionResponse(outcome.value());
    }

    public SaveAnswerResult saveAnswer(
            UUID userId,
            UUID attemptId,
            UUID questionSnapshotId,
            UUID sessionId,
            long clientSeq,
            QuestionType questionType,
            JsonNode rawPayload) {
        if (sessionId == null) {
            throw new IllegalArgumentException("sessionId is required");
        }
        if (clientSeq < 0L) {
            throw new IllegalArgumentException("clientSeq must be non-negative");
        }
        if (questionType == null) {
            throw new IllegalArgumentException("questionType is required");
        }

        loadVerifiedNonAdminUser(userId);
        UUID assessmentId = attemptRepository.findAssessmentIdById(attemptId)
                .orElseThrow(() -> new ResourceNotFoundException("Attempt not found"));
        if (stopMarkerRepository.existsById(assessmentId)) {
            throw new ConflictException(ErrorCode.ASSESSMENT_STOPPED, "This assessment has been stopped");
        }

        TxOutcome<SaveAnswerResult> outcome = transactionTemplate.execute(status -> {
            Assessment assessment = assessmentRepository.findByIdForShare(assessmentId)
                    .orElseThrow(() -> new ResourceNotFoundException("Assessment not found"));
            if (assessment.getStatus() != AssessmentStatus.PUBLISHED) {
                throw new ResourceNotFoundException("Assessment not found");
            }
            if (assessment.getStoppedAt() != null) {
                throw new ConflictException(ErrorCode.ASSESSMENT_STOPPED, "This assessment has been stopped");
            }

            Attempt attempt = attemptRepository.findByIdForShare(attemptId)
                    .orElseThrow(() -> new ResourceNotFoundException("Attempt not found"));
            if (!attempt.getUserId().equals(userId)) {
                throw new ResourceNotFoundException("Attempt not found");
            }

            switch (attempt.getStatus()) {
                case TERMINATED -> throw new ConflictException(
                        ErrorCode.ATTEMPT_TERMINATED,
                        "Your attempt was terminated by an administrator");
                case SUBMITTED, STOPPED, RESET -> throw new ConflictException(
                        ErrorCode.ATTEMPT_ALREADY_FINALIZED,
                        "Your attempt has already been finalized");
                case EXPIRED -> throw new ConflictException(
                        ErrorCode.ATTEMPT_EXPIRED,
                        "Your attempt has expired");
                case IN_PROGRESS -> {
                    // continue
                }
            }

            if (!Objects.equals(attempt.getActiveSessionId(), sessionId)) {
                throw new ConflictException(
                        ErrorCode.ATTEMPT_SESSION_TAKEN_OVER,
                        "Your session was taken over by another tab or device");
            }

            Instant now = clock.instant();
            if (isPastGraceDeadline(now, attempt.getDeadlineAt())) {
                // Release FOR SHARE before acquiring FOR UPDATE in a separate write tx.
                return TxOutcome.expiredOutcome();
            }

            AssessmentQuestionSnapshot snapshot = snapshotRepository
                    .findWithOptionsByIdAndAssessmentId(questionSnapshotId, assessmentId)
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Question does not belong to this assessment"));

            String canonicalPayload = scoringService
                    .getHandler(questionType)
                    .validateAndNormalizeAnswer(snapshot, rawPayload);

            UpsertAnswerOutcome upsertOutcome = attemptAnswerRepository.upsertAnswerIfNewer(
                    attemptId,
                    questionSnapshotId,
                    questionType,
                    canonicalPayload,
                    attempt.getSessionEpoch(),
                    clientSeq,
                    now);

            if (upsertOutcome == UpsertAnswerOutcome.QUESTION_NOT_IN_ASSESSMENT) {
                throw new IllegalArgumentException("Question does not belong to this assessment");
            }
            if (upsertOutcome == UpsertAnswerOutcome.STALE_OR_DUPLICATE) {
                boolean exactRetry = attemptAnswerRepository.matchesExistingAnswer(
                        attemptId,
                        questionSnapshotId,
                        attempt.getSessionEpoch(),
                        clientSeq,
                        canonicalPayload);
                if (!exactRetry) {
                    throw new ConflictException(
                            ErrorCode.ATTEMPT_STALE_WRITE,
                            "A newer answer has already been saved for this question");
                }
            }

            return TxOutcome.ok(new SaveAnswerResult(
                    attemptId,
                    questionSnapshotId,
                    attempt.getSessionEpoch(),
                    clientSeq,
                    now));
        });

        if (outcome == null || outcome.expired()) {
            finalizeAttemptAsExpiredIfStillInProgress(assessmentId, attemptId);
            throw new ConflictException(ErrorCode.ATTEMPT_EXPIRED, "Attempt deadline has expired");
        }
        return outcome.value();
    }

    public AttemptSubmitResponse submitAttempt(UUID userId, UUID attemptId, UUID sessionId) {
        if (sessionId == null) {
            throw new IllegalArgumentException("sessionId is required");
        }
        loadVerifiedNonAdminUser(userId);
        UUID assessmentId = attemptRepository.findAssessmentIdById(attemptId)
                .orElseThrow(() -> new ResourceNotFoundException("Attempt not found"));

        TxOutcome<AttemptSubmitResponse> outcome = transactionTemplate.execute(status -> {
            Assessment assessment = assessmentRepository.findByIdForShare(assessmentId)
                    .orElseThrow(() -> new ResourceNotFoundException("Assessment not found"));
            Attempt attempt = attemptRepository.findByIdForUpdate(attemptId)
                    .orElseThrow(() -> new ResourceNotFoundException("Attempt not found"));

            if (!attempt.getUserId().equals(userId)) {
                throw new ResourceNotFoundException("Attempt not found");
            }

            switch (attempt.getStatus()) {
                case SUBMITTED -> {
                    // Idempotent double-click: already finalized and scored.
                    return TxOutcome.ok(new AttemptSubmitResponse(
                            attempt.getId(),
                            attempt.getStatus(),
                            attempt.getSubmittedAt(),
                            attempt.getFinalizedAt()));
                }
                case TERMINATED -> throw new ConflictException(
                        ErrorCode.ATTEMPT_TERMINATED,
                        "Your attempt was terminated by an administrator");
                case STOPPED -> throw new ConflictException(
                        ErrorCode.ASSESSMENT_STOPPED,
                        "This assessment has been stopped");
                case RESET -> throw new ConflictException(
                        ErrorCode.ATTEMPT_ALREADY_FINALIZED,
                        "Your attempt has been reset");
                case EXPIRED -> throw new ConflictException(
                        ErrorCode.ATTEMPT_EXPIRED,
                        "Your attempt has expired");
                case IN_PROGRESS -> {
                    if (assessment.getStoppedAt() != null || stopMarkerRepository.existsById(assessmentId)) {
                        throw new ConflictException(
                                ErrorCode.ASSESSMENT_STOPPED,
                                "This assessment has been stopped");
                    }
                    if (!Objects.equals(attempt.getActiveSessionId(), sessionId)) {
                        throw new ConflictException(
                                ErrorCode.ATTEMPT_SESSION_TAKEN_OVER,
                                "Your session was taken over by another tab or device");
                    }

                    Instant now = clock.instant();
                    if (isPastGraceDeadline(now, attempt.getDeadlineAt())) {
                        finalizeAsExpired(attempt, now);
                        return TxOutcome.expiredOutcome();
                    }

                    scoreAndFinalize(attempt, AttemptStatus.SUBMITTED, now, now);
                    return TxOutcome.ok(new AttemptSubmitResponse(
                            attempt.getId(),
                            attempt.getStatus(),
                            attempt.getSubmittedAt(),
                            attempt.getFinalizedAt()));
                }
            }
            throw new IllegalStateException("Unhandled attempt status");
        });

        if (outcome == null || outcome.expired()) {
            throw new ConflictException(ErrorCode.ATTEMPT_EXPIRED, "Attempt deadline has expired");
        }
        return outcome.value();
    }

    public StopAssessmentResult stopAssessment(UUID assessmentId, UUID adminId, long expectedLockVersion) {
        Instant now = clock.instant();
        // Phase 1: Validate via non-locking read and commit the lightweight stop marker first so
        // new candidate saves/starts/resumes bail out immediately without starving Phase 2's FOR UPDATE.
        transactionTemplate.executeWithoutResult(status -> {
            Assessment preview = assessmentRepository.findById(assessmentId)
                    .orElseThrow(() -> new ResourceNotFoundException("Assessment not found"));
            if (preview.getStatus() != AssessmentStatus.PUBLISHED) {
                throw new ConflictException(
                        ErrorCode.ASSESSMENT_INVALID_STATE,
                        "Only published assessments can be stopped");
            }
            if (preview.getStoppedAt() != null) {
                throw new ConflictException(
                        ErrorCode.ASSESSMENT_STOPPED,
                        "This assessment has already been stopped");
            }
            if (preview.getLockVersion() != expectedLockVersion) {
                throw new ConflictException(
                        ErrorCode.OPTIMISTIC_LOCK_CONFLICT,
                        "Assessment was modified by another user; please reload and try again");
            }
            stopMarkerRepository.markStoppingIfPublished(assessmentId, now, adminId);
        });

        // Phase 2: Acquire FOR UPDATE on the assessment, set stopped_at from the marker, then lock and score all IN_PROGRESS attempts.
        TxOutcome<StopAssessmentResult> outcome = transactionTemplate.execute(status -> {
            Assessment assessment = assessmentRepository.findByIdForUpdate(assessmentId)
                    .orElseThrow(() -> new ResourceNotFoundException("Assessment not found"));
            if (assessment.getStatus() != AssessmentStatus.PUBLISHED) {
                if (assessment.getStoppedAt() == null) {
                    // Unpublish or archive won the race after Phase 1 inserted the marker; remove the stray marker.
                    stopMarkerRepository.deleteById(assessmentId);
                }
                return TxOutcome.invalidStateOutcome();
            }
            if (assessment.getStoppedAt() != null) {
                throw new ConflictException(
                        ErrorCode.ASSESSMENT_STOPPED,
                        "This assessment has already been stopped");
            }
            if (assessment.getLockVersion() != expectedLockVersion) {
                throw new ConflictException(
                        ErrorCode.OPTIMISTIC_LOCK_CONFLICT,
                        "Assessment was modified by another user; please reload and try again");
            }

            AssessmentStopMarker marker = stopMarkerRepository.findById(assessmentId).orElse(null);
            Instant effectiveStoppedAt = marker != null ? marker.getStoppingAt() : now;
            UUID effectiveStoppedBy = marker != null ? marker.getStoppedBy() : adminId;
            return TxOutcome.ok(finalizeStopLocked(assessment, effectiveStoppedAt, effectiveStoppedBy));
        });

        if (outcome == null || outcome.expired()) {
            throw new ConflictException(
                    ErrorCode.ASSESSMENT_INVALID_STATE,
                    "Only published assessments can be stopped");
        }
        return outcome.value();
    }

    public boolean completePendingStop(UUID assessmentId) {
        return Boolean.TRUE.equals(transactionTemplate.execute(status -> {
            Assessment assessment = assessmentRepository.findByIdForUpdate(assessmentId).orElse(null);
            if (assessment == null
                    || assessment.getStatus() != AssessmentStatus.PUBLISHED
                    || assessment.getStoppedAt() != null) {
                return false;
            }
            AssessmentStopMarker marker = stopMarkerRepository.findById(assessmentId).orElse(null);
            if (marker == null) {
                return false;
            }
            finalizeStopLocked(assessment, marker.getStoppingAt(), marker.getStoppedBy());
            return true;
        }));
    }

    private StopAssessmentResult finalizeStopLocked(
            Assessment assessment,
            Instant stoppedAt,
            UUID stoppedBy) {
        assessment.setStoppedAt(stoppedAt);
        assessment.setStoppedBy(stoppedBy);
        Assessment saved = assessmentRepository.saveAndFlush(assessment);

        List<Attempt> inProgress = attemptRepository.findAllInProgressByAssessmentIdForUpdate(assessment.getId());
        if (!inProgress.isEmpty()) {
            List<AssessmentQuestionSnapshot> snapshots =
                    snapshotRepository.findWithOptionsByAssessmentIdOrderByQuestionOrderAsc(assessment.getId());
            for (Attempt attempt : inProgress) {
                scoreAndFinalizeWithSnapshots(attempt, snapshots, AttemptStatus.STOPPED, null, stoppedAt);
            }
        }

        return new StopAssessmentResult(
                saved.getId(),
                saved.getStoppedAt(),
                inProgress.size(),
                saved.getLockVersion());
    }

    public AdminAttemptActionResult removeCandidate(
            UUID assessmentId,
            UUID attemptId,
            UUID adminId,
            String reason) {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Termination reason is required");
        }
        String trimmedReason = reason.trim();

        return transactionTemplate.execute(status -> {
            assessmentRepository.findByIdForShare(assessmentId)
                    .orElseThrow(() -> new ResourceNotFoundException("Assessment not found"));

            Attempt attempt = attemptRepository.findByIdForUpdate(attemptId)
                    .orElseThrow(() -> new ResourceNotFoundException("Attempt not found"));
            if (!attempt.getAssessmentId().equals(assessmentId)) {
                throw new ResourceNotFoundException("Attempt not found");
            }
            if (attempt.getStatus() == AttemptStatus.TERMINATED) {
                throw new ConflictException(
                        ErrorCode.ATTEMPT_TERMINATED,
                        "Candidate attempt has already been terminated");
            }
            if (attempt.getStatus() != AttemptStatus.IN_PROGRESS) {
                throw new ConflictException(
                        ErrorCode.ATTEMPT_ALREADY_FINALIZED,
                        "Only in-progress attempts can be terminated");
            }

            Instant now = clock.instant();
            attempt.setTerminatedAt(now);
            attempt.setTerminatedBy(adminId);
            attempt.setTerminationReason(trimmedReason);
            scoreAndFinalize(attempt, AttemptStatus.TERMINATED, null, now);
            return toAdminActionResult(attempt);
        });
    }

    public AdminAttemptActionResult resetAttempt(UUID assessmentId, UUID attemptId, UUID adminId) {
        return transactionTemplate.execute(status -> {
            Assessment assessment = assessmentRepository.findByIdForShare(assessmentId)
                    .orElseThrow(() -> new ResourceNotFoundException("Assessment not found"));
            if (assessment.getStatus() != AssessmentStatus.PUBLISHED) {
                throw new ConflictException(
                        ErrorCode.ASSESSMENT_INVALID_STATE,
                        "Only attempts on published assessments can be reset");
            }
            if (assessment.getStoppedAt() != null || stopMarkerRepository.existsById(assessmentId)) {
                throw new ConflictException(
                        ErrorCode.ASSESSMENT_STOPPED,
                        "Cannot reset an attempt on a stopped assessment");
            }
            if (assessment.getEndsAt() != null && !clock.instant().isBefore(assessment.getEndsAt())) {
                throw new ConflictException(
                        ErrorCode.ASSESSMENT_NOT_LIVE,
                        "Cannot reset an attempt after the assessment window has ended");
            }

            Attempt attempt = attemptRepository.findByIdForUpdate(attemptId)
                    .orElseThrow(() -> new ResourceNotFoundException("Attempt not found"));
            if (!attempt.getAssessmentId().equals(assessmentId)) {
                throw new ResourceNotFoundException("Attempt not found");
            }
            if (attempt.getStatus() == AttemptStatus.RESET) {
                throw new ConflictException(
                        ErrorCode.ATTEMPT_ALREADY_FINALIZED,
                        "Attempt has already been reset");
            }

            Instant now = clock.instant();
            if (attempt.getFinalizedAt() == null) {
                attempt.setFinalizedAt(now);
            }
            attempt.setStatus(AttemptStatus.RESET);
            attempt.setActiveSessionId(null);
            attempt.setResetAt(now);
            attempt.setResetBy(adminId);
            Attempt saved = attemptRepository.saveAndFlush(attempt);
            return toAdminActionResult(saved);
        });
    }

    public AdminAttemptPageResponse listAssessmentAttempts(
            UUID assessmentId,
            int page,
            int size,
            AdminAttemptFilterStatus status,
            String search) {
        if (!assessmentRepository.existsById(assessmentId)) {
            throw new ResourceNotFoundException("Assessment not found");
        }
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        Page<AttemptRepository.AdminAttemptSummaryRow> result = attemptRepository.findAdminAttemptsPage(
                assessmentId,
                status,
                search,
                PageRequest.of(safePage, safeSize));
        AttemptRepository.AdminAttemptCounts counts = attemptRepository.findAdminAttemptCounts(assessmentId);

        List<AdminAttemptSummaryResponse> items = result.getContent().stream()
                .map(row -> new AdminAttemptSummaryResponse(
                        row.attemptId(),
                        row.assessmentId(),
                        row.userId(),
                        row.candidateEmail(),
                        row.candidateName(),
                        row.attemptNumber(),
                        row.status(),
                        row.startedAt(),
                        row.deadlineAt(),
                        row.submittedAt(),
                        row.finalizedAt(),
                        row.terminatedAt(),
                        row.terminatedBy(),
                        row.terminationReason(),
                        row.resetAt(),
                        row.resetBy(),
                        row.score(),
                        row.maxScore()))
                .toList();
        return new AdminAttemptPageResponse(
                items,
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages(),
                result.hasNext(),
                result.hasPrevious(),
                counts.notStartedCount(),
                counts.inProgressCount(),
                counts.submittedCount(),
                counts.expiredCount(),
                counts.stoppedCount(),
                counts.terminatedCount(),
                counts.resetCount());
    }

    public byte[] exportAssessmentAttemptsCsv(
            UUID assessmentId,
            AdminAttemptFilterStatus status,
            String search) {
        if (!assessmentRepository.existsById(assessmentId)) {
            throw new ResourceNotFoundException("Assessment not found");
        }
        List<AttemptRepository.AdminAttemptSummaryRow> rows =
                attemptRepository.findAdminAttemptsForExport(assessmentId, status, search);

        StringBuilder csv = new StringBuilder();
        csv.append("Candidate Email,Candidate Name,Attempt #,Status,Score,Max Score,Started At,Submitted At,Finalized At,Termination Reason\n");
        for (AttemptRepository.AdminAttemptSummaryRow row : rows) {
            csv.append(csvCell(row.candidateEmail())).append(',')
                    .append(csvCell(row.candidateName())).append(',')
                    .append(csvCell(row.attemptNumber() != null ? row.attemptNumber().toString() : "")).append(',')
                    .append(csvCell(row.status().name())).append(',')
                    .append(csvCell(row.score() != null ? row.score().toPlainString() : "")).append(',')
                    .append(csvCell(row.maxScore() != null ? row.maxScore().toPlainString() : "")).append(',')
                    .append(csvCell(row.startedAt() != null ? row.startedAt().toString() : "")).append(',')
                    .append(csvCell(row.submittedAt() != null ? row.submittedAt().toString() : "")).append(',')
                    .append(csvCell(row.finalizedAt() != null ? row.finalizedAt().toString() : "")).append(',')
                    .append(csvCell(row.terminationReason()))
                    .append('\n');
        }
        return csv.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    private static String csvCell(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String value = raw;
        char first = value.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
            value = "'" + value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    public boolean expireAttemptIfPastGrace(UUID attemptId) {
        UUID assessmentId = attemptRepository.findAssessmentIdById(attemptId).orElse(null);
        if (assessmentId == null) {
            return false;
        }
        return Boolean.TRUE.equals(finalizeAttemptAsExpiredIfStillInProgress(assessmentId, attemptId));
    }

    private boolean finalizeAttemptAsExpiredIfStillInProgress(UUID assessmentId, UUID attemptId) {
        return Boolean.TRUE.equals(transactionTemplate.execute(status -> {
            Assessment assessment = assessmentRepository.findByIdForShare(assessmentId).orElse(null);
            if (assessment == null
                    || assessment.getStoppedAt() != null
                    || stopMarkerRepository.existsById(assessmentId)) {
                return false;
            }
            Attempt attempt = attemptRepository.findByIdForUpdate(attemptId).orElse(null);
            if (attempt == null || attempt.getStatus() != AttemptStatus.IN_PROGRESS) {
                return false;
            }
            Instant now = clock.instant();
            if (isPastGraceDeadline(now, attempt.getDeadlineAt())) {
                finalizeAsExpired(attempt, now);
                return true;
            }
            return false;
        }));
    }

    private void finalizeAsExpired(Attempt attempt, Instant now) {
        scoreAndFinalize(attempt, AttemptStatus.EXPIRED, null, now);
    }

    private void scoreAndFinalize(
            Attempt attempt,
            AttemptStatus targetStatus,
            Instant submittedAt,
            Instant finalizedAt) {
        List<AssessmentQuestionSnapshot> snapshots =
                snapshotRepository.findWithOptionsByAssessmentIdOrderByQuestionOrderAsc(attempt.getAssessmentId());
        scoreAndFinalizeWithSnapshots(attempt, snapshots, targetStatus, submittedAt, finalizedAt);
    }

    private void scoreAndFinalizeWithSnapshots(
            Attempt attempt,
            List<AssessmentQuestionSnapshot> snapshots,
            AttemptStatus targetStatus,
            Instant submittedAt,
            Instant finalizedAt) {
        List<AttemptAnswer> existingAnswers = attemptAnswerRepository.findByAttemptId(attempt.getId());

        AttemptScoreSummary summary = scoringService.scoreAttempt(snapshots, existingAnswers);
        attemptAnswerRepository.batchUpdateGradingResults(summary.answerUpdates(), finalizedAt);

        attempt.setStatus(targetStatus);
        attempt.setActiveSessionId(null);
        attempt.setSubmittedAt(submittedAt);
        attempt.setFinalizedAt(finalizedAt);
        attempt.setScore(summary.totalScore());
        attempt.setMaxScore(summary.maxScore());
        attemptRepository.saveAndFlush(attempt);
    }

    private static AdminAttemptActionResult toAdminActionResult(Attempt attempt) {
        return new AdminAttemptActionResult(
                attempt.getId(),
                attempt.getAssessmentId(),
                attempt.getUserId(),
                attempt.getStatus(),
                attempt.getFinalizedAt(),
                attempt.getTerminatedAt(),
                attempt.getTerminatedBy(),
                attempt.getTerminationReason(),
                attempt.getResetAt(),
                attempt.getResetBy(),
                attempt.getScore(),
                attempt.getMaxScore());
    }

    private List<SavedAnswerItem> loadSavedAnswers(UUID attemptId) {
        return attemptAnswerRepository.findByAttemptId(attemptId).stream()
                .map(answer -> new SavedAnswerItem(
                        answer.getQuestionSnapshotId(),
                        answer.getQuestionType(),
                        objectMapper.readTree(answer.getAnswerPayload()),
                        answer.getClientSeq()))
                .toList();
    }

    private AttemptSessionResponse buildSessionResponse(AttemptSessionData data) {
        Assessment assessment = data.assessment();
        Attempt attempt = data.attempt();
        SanitizedAssessmentPaper paper = paperCacheService.getPaper(
                assessment.getId(),
                assessment.getPublishedAt());
        return new AttemptSessionResponse(
                attempt.getId(),
                assessment.getId(),
                assessment.getTitle(),
                assessment.getDescription(),
                assessment.getInstructionsMarkdown(),
                assessment.getDurationMinutes(),
                assessment.getStartsAt(),
                assessment.getEndsAt(),
                attempt.getStartedAt(),
                attempt.getDeadlineAt(),
                clock.instant(),
                attempt.getActiveSessionId(),
                attempt.getSessionEpoch(),
                attempt.getStatus(),
                paper,
                data.answers());
    }

    private User loadVerifiedNonAdminUser(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (user.getRole() == Role.ADMIN) {
            throw new AccessDeniedException("Administrators cannot take candidate assessments");
        }
        if (!user.isEnabled()) {
            throw new AccessDeniedException("Account is disabled");
        }
        if (!user.isEmailVerified()) {
            throw new EmailNotVerifiedException("Verify your email address before accessing assessments");
        }
        return user;
    }

    private static boolean isPastGraceDeadline(Instant now, Instant deadlineAt) {
        return now.isAfter(deadlineAt.plus(SAVE_GRACE_PERIOD));
    }

    private record AttemptSessionData(
            Assessment assessment,
            Attempt attempt,
            List<SavedAnswerItem> answers) {
    }

    private record TxOutcome<T>(boolean expired, T value) {
        static <T> TxOutcome<T> ok(T value) {
            return new TxOutcome<>(false, value);
        }

        static <T> TxOutcome<T> expiredOutcome() {
            return new TxOutcome<>(true, null);
        }

        static <T> TxOutcome<T> invalidStateOutcome() {
            return new TxOutcome<>(true, null);
        }
    }
}

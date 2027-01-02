package com.stackup.assessment_service.attempt.service;

import com.stackup.assessment_service.assessment.model.Assessment;
import com.stackup.assessment_service.assessment.model.AssessmentOptionSnapshot;
import com.stackup.assessment_service.assessment.model.AssessmentQuestionSnapshot;
import com.stackup.assessment_service.assessment.model.AssessmentStatus;
import com.stackup.assessment_service.assessment.model.AssessmentWindowState;
import com.stackup.assessment_service.assessment.model.ResultReleasePolicy;
import com.stackup.assessment_service.assessment.repository.AssessmentQuestionSnapshotRepository;
import com.stackup.assessment_service.assessment.repository.AssessmentRepository;
import com.stackup.assessment_service.attempt.dto.AdminAttemptDetailResponse;
import com.stackup.assessment_service.attempt.dto.AttemptPreflightResponse;
import com.stackup.assessment_service.attempt.dto.AttemptReviewResponse;
import com.stackup.assessment_service.attempt.dto.AttemptReviewResponse.ReviewOptionItem;
import com.stackup.assessment_service.attempt.dto.AttemptReviewResponse.ReviewQuestionItem;
import com.stackup.assessment_service.attempt.dto.AttemptStatusResponse;
import com.stackup.assessment_service.attempt.dto.CandidateAssessmentPageResponse;
import com.stackup.assessment_service.attempt.dto.CandidateAssessmentSummaryResponse;
import com.stackup.assessment_service.attempt.model.AnswerGradingStatus;
import com.stackup.assessment_service.attempt.model.Attempt;
import com.stackup.assessment_service.attempt.model.AttemptAnswer;
import com.stackup.assessment_service.attempt.model.AttemptStatus;
import com.stackup.assessment_service.attempt.model.QuestionType;
import com.stackup.assessment_service.attempt.repository.AssessmentInvitationRepository;
import com.stackup.assessment_service.attempt.repository.AssessmentInvitationRepositoryCustom.CandidateInvitationRow;
import com.stackup.assessment_service.attempt.repository.AssessmentInvitationRepositoryCustom.CandidatePreflightRow;
import com.stackup.assessment_service.attempt.repository.AttemptAnswerRepository;
import com.stackup.assessment_service.attempt.repository.AttemptRepository;
import com.stackup.assessment_service.auth.exception.EmailNotVerifiedException;
import com.stackup.assessment_service.common.exception.ConflictException;
import com.stackup.assessment_service.common.exception.ErrorCode;
import com.stackup.assessment_service.common.exception.ResourceNotFoundException;
import com.stackup.assessment_service.mcq.service.MarkdownMediaService;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import com.stackup.assessment_service.user.repository.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class CandidateAttemptReadService {

    private static final int MAX_PAGE_SIZE = 50;

    private final UserRepository userRepository;
    private final AssessmentRepository assessmentRepository;
    private final AssessmentInvitationRepository invitationRepository;
    private final InvitationAttemptLookup attemptLookup;
    private final AttemptRepository attemptRepository;
    private final AttemptAnswerRepository attemptAnswerRepository;
    private final AssessmentQuestionSnapshotRepository snapshotRepository;
    private final MarkdownMediaService markdownMediaService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public CandidateAttemptReadService(
            UserRepository userRepository,
            AssessmentRepository assessmentRepository,
            AssessmentInvitationRepository invitationRepository,
            InvitationAttemptLookup attemptLookup,
            AttemptRepository attemptRepository,
            AttemptAnswerRepository attemptAnswerRepository,
            AssessmentQuestionSnapshotRepository snapshotRepository,
            MarkdownMediaService markdownMediaService,
            ObjectMapper objectMapper,
            Clock clock) {
        this.userRepository = userRepository;
        this.assessmentRepository = assessmentRepository;
        this.invitationRepository = invitationRepository;
        this.attemptLookup = attemptLookup;
        this.attemptRepository = attemptRepository;
        this.attemptAnswerRepository = attemptAnswerRepository;
        this.snapshotRepository = snapshotRepository;
        this.markdownMediaService = markdownMediaService;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public CandidateAssessmentPageResponse listInvitedAssessments(UUID userId, int page, int size) {
        User user = loadVerifiedNonAdminUser(userId);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);

        Page<CandidateInvitationRow> result = invitationRepository.findCandidateInvitationsPage(
                user.getEmail(),
                PageRequest.of(safePage, safeSize));

        Instant now = clock.instant();
        List<UUID> assessmentIds = result.getContent().stream()
                .map(CandidateInvitationRow::assessmentId)
                .toList();
        Map<UUID, Attempt> activeAttemptsByAssessment = assessmentIds.isEmpty()
                ? Map.of()
                : attemptRepository.findActiveByUserIdAndAssessmentIdIn(userId, assessmentIds).stream()
                        .collect(Collectors.toMap(Attempt::getAssessmentId, Function.identity()));

        List<CandidateAssessmentSummaryResponse> items = result.getContent().stream()
                .map(row -> {
                    AssessmentWindowState windowState = AssessmentWindowState.compute(
                            row.startsAt(), row.endsAt(), now);
                    boolean stopped = attemptLookup.isStopped(row.assessmentId());
                    Attempt activeAttempt = activeAttemptsByAssessment.get(row.assessmentId());
                    AttemptStateFlags flags = computeAttemptStateFlags(activeAttempt, windowState, stopped, now);
                    ReleaseResolution release = activeAttempt != null
                            ? resolveAttemptRelease(
                                    ReleaseSchedule.from(row),
                                    activeAttempt.getStatus(),
                                    activeAttempt.getFinalizedAt(),
                                    now)
                            : new ReleaseResolution(null, false);
                    return new CandidateAssessmentSummaryResponse(
                            row.assessmentId(),
                            row.title(),
                            row.description(),
                            row.durationMinutes(),
                            row.startsAt(),
                            row.endsAt(),
                            windowState,
                            row.invitedAt(),
                            flags.attemptId(),
                            flags.attemptStatus(),
                            flags.canStart(),
                            flags.canResume(),
                            release.resultReleaseAt(),
                            release.resultsReleased());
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

        Instant now = clock.instant();
        AssessmentWindowState windowState = AssessmentWindowState.compute(row.startsAt(), row.endsAt(), now);
        boolean stopped = attemptLookup.isStopped(row.assessmentId());
        Attempt activeAttempt = attemptRepository.findActiveByAssessmentIdAndUserId(assessmentId, userId)
                .orElse(null);
        AttemptStateFlags flags = computeAttemptStateFlags(activeAttempt, windowState, stopped, now);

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
                flags.attemptId(),
                flags.attemptStatus(),
                flags.canStart(),
                flags.canResume());
    }

    private static AttemptStateFlags computeAttemptStateFlags(
            Attempt activeAttempt,
            AssessmentWindowState windowState,
            boolean stopped,
            Instant now) {
        boolean liveAndNotStopped = !stopped && windowState == AssessmentWindowState.LIVE;
        if (activeAttempt == null) {
            return new AttemptStateFlags(null, null, liveAndNotStopped, false);
        }
        String statusName = activeAttempt.getStatus().name();
        boolean canResume = liveAndNotStopped
                && activeAttempt.getStatus() == AttemptStatus.IN_PROGRESS
                && !now.isAfter(activeAttempt.getDeadlineAt().plus(AttemptService.SAVE_GRACE_PERIOD));
        return new AttemptStateFlags(activeAttempt.getId(), statusName, false, canResume);
    }

    private record AttemptStateFlags(
            UUID attemptId,
            String attemptStatus,
            boolean canStart,
            boolean canResume) {
    }

    @Transactional(readOnly = true)
    public AttemptStatusResponse getAttemptStatus(UUID userId, UUID attemptId) {
        loadVerifiedNonAdminUser(userId);
        Attempt attempt = attemptRepository.findById(attemptId)
                .orElseThrow(() -> new ResourceNotFoundException("Attempt not found"));
        if (!attempt.getUserId().equals(userId)) {
            throw new ResourceNotFoundException("Attempt not found");
        }

        Assessment assessment = assessmentRepository.findById(attempt.getAssessmentId())
                .orElseThrow(() -> new ResourceNotFoundException("Assessment not found"));
        Instant now = clock.instant();
        ReleaseResolution release = resolveAttemptRelease(
                ReleaseSchedule.from(assessment),
                attempt.getStatus(),
                attempt.getFinalizedAt(),
                now);
        int answeredCount = attemptAnswerRepository.countAnsweredByAttemptId(attempt.getId());
        int questionCount = snapshotRepository.countByAssessmentId(assessment.getId());

        return new AttemptStatusResponse(
                attempt.getId(),
                assessment.getId(),
                assessment.getTitle(),
                assessment.getDurationMinutes(),
                attempt.getStatus(),
                attempt.getStartedAt(),
                attempt.getDeadlineAt(),
                now,
                attempt.getSubmittedAt(),
                attempt.getFinalizedAt(),
                assessment.getResultReleasePolicy(),
                release.resultReleaseAt(),
                release.resultsReleased(),
                answeredCount,
                questionCount);
    }

    @Transactional(readOnly = true)
    public AttemptReviewResponse getAttemptReview(UUID userId, UUID attemptId) {
        loadVerifiedNonAdminUser(userId);
        Attempt attempt = attemptRepository.findById(attemptId)
                .orElseThrow(() -> new ResourceNotFoundException("Attempt not found"));
        if (!attempt.getUserId().equals(userId)) {
            throw new ResourceNotFoundException("Attempt not found");
        }

        switch (attempt.getStatus()) {
            case TERMINATED -> throw new ConflictException(
                    ErrorCode.ATTEMPT_TERMINATED,
                    "Removed candidates cannot view attempt review");
            case RESET -> throw new ConflictException(
                    ErrorCode.ATTEMPT_ALREADY_FINALIZED,
                    "Reset attempts cannot be reviewed");
            case IN_PROGRESS -> throw new ConflictException(
                    ErrorCode.ATTEMPT_ALREADY_FINALIZED,
                    "Attempt is still in progress");
            case SUBMITTED, EXPIRED, STOPPED -> {
                // continue
            }
        }

        Assessment assessment = assessmentRepository.findById(attempt.getAssessmentId())
                .orElseThrow(() -> new ResourceNotFoundException("Assessment not found"));
        Instant now = clock.instant();
        ReleaseResolution release = resolveAttemptRelease(
                ReleaseSchedule.from(assessment),
                attempt.getStatus(),
                attempt.getFinalizedAt(),
                now);
        if (!release.resultsReleased()) {
            throw new ConflictException(
                    ErrorCode.ASSESSMENT_NOT_LIVE,
                    "Results are not available until released");
        }

        List<ReviewQuestionItem> questions = buildReviewQuestionItems(assessment.getId(), attempt.getId());

        return new AttemptReviewResponse(
                attempt.getId(),
                assessment.getId(),
                assessment.getTitle(),
                attempt.getStatus(),
                attempt.getStartedAt(),
                attempt.getDeadlineAt(),
                attempt.getSubmittedAt(),
                attempt.getFinalizedAt(),
                release.resultReleaseAt(),
                attempt.getScore(),
                attempt.getMaxScore(),
                questions);
    }

    @Transactional(readOnly = true)
    public AdminAttemptDetailResponse getAdminAttemptDetail(UUID assessmentId, UUID attemptId) {
        Attempt attempt = attemptRepository.findById(attemptId)
                .orElseThrow(() -> new ResourceNotFoundException("Attempt not found"));
        if (!attempt.getAssessmentId().equals(assessmentId)) {
            throw new ResourceNotFoundException("Attempt not found");
        }
        String candidateName = userRepository.findById(attempt.getUserId())
                .map(User::getFullName)
                .orElse(null);

        List<ReviewQuestionItem> questions = buildReviewQuestionItems(assessmentId, attempt.getId());
        return new AdminAttemptDetailResponse(
                attempt.getId(),
                attempt.getAssessmentId(),
                attempt.getUserId(),
                attempt.getCandidateEmail(),
                candidateName,
                attempt.getAttemptNumber(),
                attempt.getStatus(),
                attempt.getStartedAt(),
                attempt.getDeadlineAt(),
                attempt.getSubmittedAt(),
                attempt.getFinalizedAt(),
                attempt.getTerminatedAt(),
                attempt.getTerminatedBy(),
                attempt.getTerminationReason(),
                attempt.getResetAt(),
                attempt.getResetBy(),
                attempt.getScore(),
                attempt.getMaxScore(),
                questions);
    }

    private List<ReviewQuestionItem> buildReviewQuestionItems(UUID assessmentId, UUID attemptId) {
        List<AssessmentQuestionSnapshot> snapshots =
                snapshotRepository.findWithOptionsByAssessmentIdOrderByQuestionOrderAsc(assessmentId);
        Map<UUID, AttemptAnswer> answersByQuestion = attemptAnswerRepository.findByAttemptId(attemptId)
                .stream()
                .collect(Collectors.toMap(AttemptAnswer::getQuestionSnapshotId, Function.identity()));

        return snapshots.stream()
                .map(snap -> {
                    AttemptAnswer ans = answersByQuestion.get(snap.getId());
                    JsonNode candidatePayload = ans != null
                            ? objectMapper.readTree(ans.getAnswerPayload())
                            : null;
                    AnswerGradingStatus gradingStatus = ans != null
                            ? ans.getGradingStatus()
                            : AnswerGradingStatus.PENDING;
                    BigDecimal marksAwarded = ans != null
                            ? ans.getMarksAwarded()
                            : BigDecimal.ZERO.setScale(2);

                    List<ReviewOptionItem> options = snap.getOptions().stream()
                            .sorted(Comparator.comparingInt(AssessmentOptionSnapshot::getOptionOrder))
                            .map(opt -> new ReviewOptionItem(
                                    opt.getId(),
                                    opt.getOptionOrder(),
                                    markdownMediaService.expandForResponse(opt.getLabelMarkdown()),
                                    opt.isCorrect()))
                            .toList();

                    return new ReviewQuestionItem(
                            snap.getId(),
                            snap.getQuestionOrder(),
                            QuestionType.MCQ,
                            snap.getMarks(),
                            snap.getNegativeMarks(),
                            markdownMediaService.expandForResponse(snap.getPromptMarkdown()),
                            snap.getDifficulty(),
                            snap.getSelectionMode(),
                            markdownMediaService.expandForResponse(snap.getExplanationMarkdown()),
                            options,
                            candidatePayload,
                            gradingStatus,
                            marksAwarded);
                })
                .toList();
    }

    private static ReleaseResolution resolveAttemptRelease(
            ReleaseSchedule schedule,
            AttemptStatus attemptStatus,
            Instant attemptFinalizedAt,
            Instant now) {
        if (attemptStatus == null
                || attemptStatus == AttemptStatus.IN_PROGRESS
                || attemptStatus == AttemptStatus.TERMINATED
                || attemptStatus == AttemptStatus.RESET) {
            return new ReleaseResolution(null, false);
        }

        Instant effectiveReleaseAt;
        if (schedule.stoppedAt() != null) {
            effectiveReleaseAt = schedule.stoppedAt();
        } else if (schedule.resultsReleasedAt() != null) {
            effectiveReleaseAt = schedule.resultsReleasedAt();
        } else {
            ResultReleasePolicy effectivePolicy = schedule.policy() != null
                    ? schedule.policy()
                    : ResultReleasePolicy.AFTER_WINDOW_ENDS;
            effectiveReleaseAt = switch (effectivePolicy) {
                case IMMEDIATELY_ON_SUBMIT -> attemptFinalizedAt;
                case SCHEDULED_AT -> schedule.resultsReleaseAt();
                case AFTER_WINDOW_ENDS -> schedule.endsAt();
            };
        }
        boolean released = effectiveReleaseAt != null && !now.isBefore(effectiveReleaseAt);
        return new ReleaseResolution(effectiveReleaseAt, released);
    }

    private record ReleaseSchedule(
            ResultReleasePolicy policy,
            Instant endsAt,
            Instant stoppedAt,
            Instant resultsReleaseAt,
            Instant resultsReleasedAt) {

        static ReleaseSchedule from(Assessment assessment) {
            return new ReleaseSchedule(
                    assessment.getResultReleasePolicy(),
                    assessment.getEndsAt(),
                    assessment.getStoppedAt(),
                    assessment.getResultsReleaseAt(),
                    assessment.getResultsReleasedAt());
        }

        static ReleaseSchedule from(CandidateInvitationRow row) {
            return new ReleaseSchedule(
                    row.resultReleasePolicy(),
                    row.endsAt(),
                    row.stoppedAt(),
                    row.resultsReleaseAt(),
                    row.resultsReleasedAt());
        }
    }

    record ReleaseResolution(Instant resultReleaseAt, boolean resultsReleased) {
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
}

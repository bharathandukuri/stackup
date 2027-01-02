package com.stackup.assessment_service.assessment.service;

import com.stackup.assessment_service.assessment.dto.AssessmentActionRequest;
import com.stackup.assessment_service.assessment.dto.AssessmentOptionResponse;
import com.stackup.assessment_service.assessment.dto.AssessmentPageResponse;
import com.stackup.assessment_service.assessment.dto.AssessmentQuestionItemRequest;
import com.stackup.assessment_service.assessment.dto.AssessmentQuestionResponse;
import com.stackup.assessment_service.assessment.dto.AssessmentResponse;
import com.stackup.assessment_service.assessment.dto.AssessmentSummaryResponse;
import com.stackup.assessment_service.assessment.dto.CreateAssessmentRequest;
import com.stackup.assessment_service.assessment.dto.ReplaceAssessmentQuestionsRequest;
import com.stackup.assessment_service.assessment.dto.UpdateAssessmentRequest;
import com.stackup.assessment_service.assessment.model.Assessment;
import com.stackup.assessment_service.assessment.model.AssessmentOptionSnapshot;
import com.stackup.assessment_service.assessment.model.AssessmentQuestion;
import com.stackup.assessment_service.assessment.model.AssessmentQuestionMediaRef;
import com.stackup.assessment_service.assessment.model.AssessmentQuestionMediaRefId;
import com.stackup.assessment_service.assessment.model.AssessmentQuestionSnapshot;
import com.stackup.assessment_service.assessment.model.AssessmentStatus;
import com.stackup.assessment_service.assessment.model.AssessmentWindowState;
import com.stackup.assessment_service.assessment.model.ResultReleasePolicy;
import com.stackup.assessment_service.assessment.repository.AssessmentDraftQuestionRow;
import com.stackup.assessment_service.assessment.repository.AssessmentFilter;
import com.stackup.assessment_service.assessment.repository.AssessmentQuestionMediaRefRepository;
import com.stackup.assessment_service.assessment.repository.AssessmentQuestionRepository;
import com.stackup.assessment_service.assessment.repository.AssessmentQuestionSnapshotRepository;
import com.stackup.assessment_service.assessment.repository.AssessmentRepository;
import com.stackup.assessment_service.assessment.repository.AssessmentRepositoryCustom.DraftQuestionCommand;
import com.stackup.assessment_service.assessment.repository.AssessmentSummaryRow;
import com.stackup.assessment_service.attempt.repository.AssessmentInvitationRepository;
import com.stackup.assessment_service.attempt.repository.AssessmentStopMarkerRepository;
import com.stackup.assessment_service.attempt.repository.InvitationEmailOutboxRepository;
import com.stackup.assessment_service.common.exception.ConflictException;
import com.stackup.assessment_service.common.exception.ErrorCode;
import com.stackup.assessment_service.common.exception.ResourceNotFoundException;
import com.stackup.assessment_service.mcq.model.Mcq;
import com.stackup.assessment_service.mcq.model.McqOption;
import com.stackup.assessment_service.mcq.model.McqStatus;
import com.stackup.assessment_service.mcq.repository.McqRepository;
import com.stackup.assessment_service.mcq.service.MarkdownMediaService;
import com.stackup.assessment_service.media.service.MediaDeletionService;
import com.stackup.assessment_service.media.service.MediaStorageService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

@Service
public class AssessmentService {

    private static final int MAX_DEADLOCK_RETRIES = 3;

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "createdAt",
            "updatedAt",
            "startsAt",
            "title",
            "durationMinutes");

    private final AssessmentRepository assessmentRepository;
    private final AssessmentQuestionRepository assessmentQuestionRepository;
    private final AssessmentQuestionSnapshotRepository snapshotRepository;
    private final AssessmentQuestionMediaRefRepository snapshotMediaRefRepository;
    private final McqRepository mcqRepository;
    private final MarkdownMediaService markdownMediaService;
    private final MediaStorageService mediaStorageService;
    private final MediaDeletionService mediaDeletionService;
    private final AssessmentAttemptGuard attemptGuard;
    private final AssessmentInvitationRepository invitationRepository;
    private final AssessmentStopMarkerRepository stopMarkerRepository;
    private final InvitationEmailOutboxRepository outboxRepository;
    private final TransactionTemplate transactionTemplate;

    @Autowired
    public AssessmentService(
            AssessmentRepository assessmentRepository,
            AssessmentQuestionRepository assessmentQuestionRepository,
            AssessmentQuestionSnapshotRepository snapshotRepository,
            AssessmentQuestionMediaRefRepository snapshotMediaRefRepository,
            McqRepository mcqRepository,
            MarkdownMediaService markdownMediaService,
            MediaStorageService mediaStorageService,
            MediaDeletionService mediaDeletionService,
            AssessmentAttemptGuard attemptGuard,
            AssessmentInvitationRepository invitationRepository,
            AssessmentStopMarkerRepository stopMarkerRepository,
            InvitationEmailOutboxRepository outboxRepository,
            PlatformTransactionManager transactionManager) {
        this.assessmentRepository = assessmentRepository;
        this.assessmentQuestionRepository = assessmentQuestionRepository;
        this.snapshotRepository = snapshotRepository;
        this.snapshotMediaRefRepository = snapshotMediaRefRepository;
        this.mcqRepository = mcqRepository;
        this.markdownMediaService = markdownMediaService;
        this.mediaStorageService = mediaStorageService;
        this.mediaDeletionService = mediaDeletionService;
        this.attemptGuard = attemptGuard;
        this.invitationRepository = invitationRepository;
        this.stopMarkerRepository = stopMarkerRepository;
        this.outboxRepository = outboxRepository;
        this.transactionTemplate = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
    }

    @Transactional(readOnly = true)
    public AssessmentPageResponse listAssessments(
            int rawPage,
            int rawSize,
            AssessmentStatus status,
            AssessmentWindowState windowState,
            String search,
            String rawSortBy,
            String rawSortDir) {
        int page = Math.max(rawPage, 0);
        int size = Math.min(Math.max(rawSize, 1), 100);
        String sortField = rawSortBy != null && ALLOWED_SORT_FIELDS.contains(rawSortBy)
                ? rawSortBy
                : "createdAt";
        Sort.Direction direction = "asc".equalsIgnoreCase(rawSortDir)
                ? Sort.Direction.ASC
                : Sort.Direction.DESC;

        Page<AssessmentSummaryRow> result = assessmentRepository.findSummaryPage(
                new AssessmentFilter(status, windowState, search),
                PageRequest.of(page, size, Sort.by(direction, sortField)));

        Instant now = Instant.now();
        List<AssessmentSummaryResponse> items = result.getContent().stream()
                .map(row -> new AssessmentSummaryResponse(
                        row.id(),
                        row.title(),
                        row.status(),
                        AssessmentWindowState.compute(row.startsAt(), row.endsAt(), now),
                        row.durationMinutes(),
                        row.startsAt(),
                        row.endsAt(),
                        row.publishedAt(),
                        row.archivedAt(),
                        row.resultReleasePolicy(),
                        row.resultsReleaseAt(),
                        row.resultsReleasedAt(),
                        row.questionCount(),
                        row.totalMarks(),
                        row.lockVersion(),
                        row.createdAt(),
                        row.updatedAt()))
                .toList();

        return new AssessmentPageResponse(
                items,
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages(),
                result.hasNext(),
                result.hasPrevious());
    }

    @Transactional(readOnly = true)
    public AssessmentResponse getAssessment(UUID id) {
        Assessment assessment = findOrThrow(id);
        return buildDetailResponse(assessment, assessment.getLockVersion());
    }

    public AssessmentResponse createAssessment(CreateAssessmentRequest request, UUID actorUserId) {
        return executeInTxWithDeadlockRetry(() -> {
            Assessment assessment = new Assessment();
            applyDraftScheduleAndRelease(
                    assessment,
                    request.title(),
                    request.description(),
                    request.instructionsMarkdown(),
                    request.durationMinutes(),
                    request.startsAt(),
                    request.endsAt(),
                    request.resultReleasePolicy(),
                    request.resultsReleaseAt());
            assessment.setStatus(AssessmentStatus.DRAFT);
            assessment.setCreatedBy(actorUserId);

            Assessment saved = assessmentRepository.saveAndFlush(assessment);
            return buildDetailResponse(saved, saved.getLockVersion());
        });
    }

    public AssessmentResponse updateAssessment(UUID id, UpdateAssessmentRequest request) {
        return executeInTxWithDeadlockRetry(() -> {
            Assessment assessment = findByIdForUpdateOrThrow(id);
            if (assessment.getStatus() != AssessmentStatus.DRAFT) {
                throw new ConflictException(
                        ErrorCode.ASSESSMENT_NOT_EDITABLE,
                        "Only draft assessments can be edited");
            }
            verifyLockVersion(assessment, request.lockVersion());
            applyDraftScheduleAndRelease(
                    assessment,
                    request.title(),
                    request.description(),
                    request.instructionsMarkdown(),
                    request.durationMinutes(),
                    request.startsAt(),
                    request.endsAt(),
                    request.resultReleasePolicy(),
                    request.resultsReleaseAt());

            Assessment saved = assessmentRepository.saveAndFlush(assessment);
            return buildDetailResponse(saved, saved.getLockVersion());
        });
    }

    public AssessmentResponse replaceQuestions(UUID id, ReplaceAssessmentQuestionsRequest request) {
        List<DraftQuestionCommand> commands = validateAndNormalizeQuestions(request.questions());

        return executeInTxWithDeadlockRetry(() -> {
            Assessment assessment = findByIdForUpdateOrThrow(id);
            if (assessment.getStatus() != AssessmentStatus.DRAFT) {
                throw new ConflictException(
                        ErrorCode.ASSESSMENT_NOT_EDITABLE,
                        "Questions can only be modified on a draft assessment");
            }
            verifyLockVersion(assessment, request.lockVersion());

            if (!commands.isEmpty()) {
                List<UUID> requestedMcqIds = commands.stream().map(DraftQuestionCommand::mcqId).toList();
                // Lock source MCQs before inserting references so concurrent deletes serialize cleanly.
                List<UUID> lockedMcqIds = mcqRepository.lockByIdsForUpdate(requestedMcqIds);
                if (lockedMcqIds.size() != requestedMcqIds.size()) {
                    throw new ConflictException(
                            ErrorCode.MCQ_IN_USE,
                            "One or more selected MCQs do not exist or were deleted concurrently");
                }
                List<Mcq> mcqs = mcqRepository.findAllById(requestedMcqIds);
                for (Mcq mcq : mcqs) {
                    if (mcq.getStatus() != McqStatus.PUBLISHED) {
                        throw new ConflictException(
                                ErrorCode.MCQ_NOT_PUBLISHED,
                                "Only published MCQs can be added to an assessment");
                    }
                }
            }

            Long updatedVersion;
            try {
                updatedVersion = assessmentRepository.replaceDraftQuestions(
                        id,
                        request.lockVersion(),
                        commands);
            } catch (DataIntegrityViolationException ex) {
                if (isForeignKeyViolation(ex)) {
                    throw new ConflictException(
                            ErrorCode.MCQ_IN_USE,
                            "One or more selected MCQs were deleted concurrently");
                }
                throw ex;
            }

            if (updatedVersion == null) {
                throw new ConflictException(
                        ErrorCode.OPTIMISTIC_LOCK_CONFLICT,
                        "Assessment was modified by another request. Please refresh and try again.");
            }

            return buildDetailResponse(assessment, updatedVersion);
        });
    }

    public AssessmentResponse publishAssessment(UUID id, AssessmentActionRequest request) {
        return executeInTxWithDeadlockRetry(() -> {
            Assessment assessment = findByIdForUpdateOrThrow(id);
            if (assessment.getStatus() != AssessmentStatus.DRAFT) {
                throw new ConflictException(
                        ErrorCode.ASSESSMENT_INVALID_STATE,
                        "Only draft assessments can be published");
            }
            verifyLockVersion(assessment, request.lockVersion());
            stopMarkerRepository.deleteById(id);

            Instant now = Instant.now();
            validatePublishSchedule(assessment.getStartsAt(), assessment.getEndsAt(), assessment.getDurationMinutes(), now);
            validateReleasePolicy(
                    assessment.getResultReleasePolicy(),
                    assessment.getResultsReleaseAt(),
                    assessment.getEndsAt());

            List<AssessmentQuestion> draftQuestions =
                    assessmentQuestionRepository.findAllByAssessmentIdOrderByQuestionOrderAsc(id);
            if (draftQuestions.isEmpty()) {
                throw new IllegalArgumentException("Cannot publish an assessment without at least one question");
            }

            List<UUID> orderedMcqIds = draftQuestions.stream().map(AssessmentQuestion::getMcqId).toList();

            // Canonical lock order: lock source MCQs first, read their content, then lock stored_files.
            List<UUID> lockedMcqIds = mcqRepository.lockByIdsForUpdate(orderedMcqIds);
            if (lockedMcqIds.size() != orderedMcqIds.size()) {
                throw new ConflictException(
                        ErrorCode.MCQ_IN_USE,
                        "One or more source MCQs could not be locked for publishing");
            }

            Map<UUID, Mcq> mcqsById = new LinkedHashMap<>();
            for (Mcq mcq : mcqRepository.findAllWithOptionsByIdIn(orderedMcqIds)) {
                if (mcq.getStatus() != McqStatus.PUBLISHED) {
                    throw new ConflictException(
                            ErrorCode.MCQ_NOT_PUBLISHED,
                            "All questions in an assessment must be published before publishing the assessment");
                }
                mcqsById.put(mcq.getId(), mcq);
            }

            Set<UUID> allReferencedFiles = new TreeSet<>();
            Map<UUID, Set<UUID>> filesByQuestionMcqId = new LinkedHashMap<>();
            for (UUID mcqId : orderedMcqIds) {
                Mcq mcq = mcqsById.get(mcqId);
                List<String> fields = collectMcqMarkdownFields(mcq);
                Set<UUID> questionFileIds = markdownMediaService.extractReferencedFileIds(fields);
                filesByQuestionMcqId.put(mcqId, questionFileIds);
                allReferencedFiles.addAll(questionFileIds);
            }

            if (!allReferencedFiles.isEmpty()) {
                Set<UUID> lockedFiles = mediaStorageService.lockAndTouchExistingFileIds(allReferencedFiles);
                for (UUID requiredFileId : allReferencedFiles) {
                    if (!lockedFiles.contains(requiredFileId)) {
                        throw new IllegalArgumentException("Referenced media file does not exist: " + requiredFileId);
                    }
                }
            }

            List<AssessmentQuestionSnapshot> snapshotsToSave = new ArrayList<>(draftQuestions.size());
            Map<UUID, Set<UUID>> mediaRefsBySourceMcq = new LinkedHashMap<>();
            for (int i = 0; i < draftQuestions.size(); i++) {
                AssessmentQuestion draftQ = draftQuestions.get(i);
                Mcq sourceMcq = mcqsById.get(draftQ.getMcqId());

                AssessmentQuestionSnapshot snapshot = new AssessmentQuestionSnapshot();
                snapshot.setAssessmentId(id);
                snapshot.setSourceMcqId(sourceMcq.getId());
                snapshot.setQuestionOrder(i);
                snapshot.setMarks(draftQ.getMarks());
                snapshot.setNegativeMarks(draftQ.getNegativeMarks());
                snapshot.setPromptMarkdown(sourceMcq.getPromptMarkdown());
                snapshot.setExplanationMarkdown(sourceMcq.getExplanationMarkdown());
                snapshot.setDifficulty(sourceMcq.getDifficulty());
                snapshot.setSelectionMode(sourceMcq.getSelectionMode());

                List<AssessmentOptionSnapshot> optionSnapshots = new ArrayList<>(sourceMcq.getOptions().size());
                for (McqOption opt : sourceMcq.getOptions()) {
                    AssessmentOptionSnapshot optSnap = new AssessmentOptionSnapshot();
                    optSnap.setSourceOptionId(opt.getId());
                    optSnap.setOptionOrder(opt.getOptionOrder());
                    optSnap.setLabelMarkdown(opt.getLabelMarkdown());
                    optSnap.setCorrect(opt.isCorrect());
                    optionSnapshots.add(optSnap);
                }
                snapshot.replaceOptions(optionSnapshots);
                snapshotsToSave.add(snapshot);
                mediaRefsBySourceMcq.put(sourceMcq.getId(), filesByQuestionMcqId.getOrDefault(sourceMcq.getId(), Set.of()));
            }

            List<AssessmentQuestionSnapshot> savedSnapshots = snapshotRepository.saveAllAndFlush(snapshotsToSave);
            List<AssessmentQuestionMediaRef> mediaRefs = new ArrayList<>();
            for (AssessmentQuestionSnapshot savedSnapshot : savedSnapshots) {
                Set<UUID> fileIds = mediaRefsBySourceMcq.getOrDefault(savedSnapshot.getSourceMcqId(), Set.of());
                for (UUID fileId : fileIds) {
                    mediaRefs.add(new AssessmentQuestionMediaRef(
                            new AssessmentQuestionMediaRefId(savedSnapshot.getId(), fileId)));
                }
            }
            if (!mediaRefs.isEmpty()) {
                snapshotMediaRefRepository.saveAllAndFlush(mediaRefs);
            }

            assessment.setStatus(AssessmentStatus.PUBLISHED);
            assessment.setPublishedAt(now);
            Assessment saved = assessmentRepository.saveAndFlush(assessment);
            return buildDetailResponse(saved, saved.getLockVersion());
        });
    }

    public AssessmentResponse unpublishAssessment(UUID id, AssessmentActionRequest request) {
        return executeInTxWithDeadlockRetry(() -> {
            Assessment assessment = findByIdForUpdateOrThrow(id);
            if (assessment.getStatus() != AssessmentStatus.PUBLISHED) {
                throw new ConflictException(
                        ErrorCode.ASSESSMENT_INVALID_STATE,
                        "Only published assessments can be unpublished");
            }
            verifyLockVersion(assessment, request.lockVersion());

            if (assessment.getStoppedAt() != null || stopMarkerRepository.existsById(id)) {
                throw new ConflictException(
                        ErrorCode.ASSESSMENT_STOPPED,
                        "Cannot unpublish a stopped assessment");
            }

            if (attemptGuard.hasAttempts(id)) {
                throw new ConflictException(
                        ErrorCode.ASSESSMENT_IN_USE,
                        "Cannot unpublish an assessment that already has candidate attempts");
            }

            Set<UUID> candidateFileIds = new TreeSet<>(snapshotMediaRefRepository.findFileIdsByAssessmentId(id));
            snapshotRepository.deleteByAssessmentId(id);

            Instant now = Instant.now();
            assessment.setStatus(AssessmentStatus.DRAFT);
            assessment.setPublishedAt(null);
            assessment.setResultsReleasedAt(null);
            Assessment saved = assessmentRepository.saveAndFlush(assessment);

            outboxRepository.skipPendingByAssessmentId(id, "Assessment unpublished before send", now);
            invitationRepository.markPendingInvitationsNotSentOnUnpublish(
                    id,
                    "Assessment unpublished before send; resend after republishing",
                    now);

            if (mediaDeletionService != null && !candidateFileIds.isEmpty()) {
                mediaDeletionService.deleteIfUnreferencedImmediately(candidateFileIds);
            }

            return buildDetailResponse(saved, saved.getLockVersion());
        });
    }

    public AssessmentResponse archiveAssessment(UUID id, AssessmentActionRequest request) {
        return executeInTxWithDeadlockRetry(() -> {
            Assessment assessment = findByIdForUpdateOrThrow(id);
            if (assessment.getStatus() != AssessmentStatus.PUBLISHED) {
                throw new ConflictException(
                        ErrorCode.ASSESSMENT_INVALID_STATE,
                        "Only published assessments can be archived");
            }
            verifyLockVersion(assessment, request.lockVersion());
            if (assessment.getStoppedAt() == null && stopMarkerRepository.existsById(id)) {
                throw new ConflictException(
                        ErrorCode.ASSESSMENT_STOPPED,
                        "Assessment stop is in progress; retry after stop completes");
            }

            assessment.setStatus(AssessmentStatus.ARCHIVED);
            assessment.setArchivedAt(Instant.now());
            Assessment saved = assessmentRepository.saveAndFlush(assessment);
            return buildDetailResponse(saved, saved.getLockVersion());
        });
    }

    public AssessmentResponse releaseResultsNow(UUID id, AssessmentActionRequest request) {
        return executeInTxWithDeadlockRetry(() -> {
            Assessment assessment = findByIdForUpdateOrThrow(id);
            if (assessment.getStatus() != AssessmentStatus.PUBLISHED
                    && assessment.getStatus() != AssessmentStatus.ARCHIVED) {
                throw new ConflictException(
                        ErrorCode.ASSESSMENT_INVALID_STATE,
                        "Only published or archived assessments can release results");
            }
            verifyLockVersion(assessment, request.lockVersion());
            if (assessment.getStoppedAt() == null && stopMarkerRepository.existsById(id)) {
                throw new ConflictException(
                        ErrorCode.ASSESSMENT_STOPPED,
                        "Assessment stop is in progress; retry after stop completes");
            }

            Instant now = Instant.now();
            AssessmentWindowState windowState = AssessmentWindowState.compute(
                    assessment.getStartsAt(),
                    assessment.getEndsAt(),
                    now);
            if (windowState != AssessmentWindowState.ENDED) {
                throw new ConflictException(
                        ErrorCode.ASSESSMENT_INVALID_STATE,
                        "Results can only be released manually after the assessment window has ended");
            }

            boolean alreadyReleased = assessment.getStoppedAt() != null
                    || assessment.getResultsReleasedAt() != null
                    || assessment.getResultReleasePolicy() != ResultReleasePolicy.SCHEDULED_AT
                    || assessment.getResultsReleaseAt() == null
                    || !now.isBefore(assessment.getResultsReleaseAt());
            if (alreadyReleased) {
                throw new ConflictException(
                        ErrorCode.ASSESSMENT_INVALID_STATE,
                        "Results are already released for this assessment");
            }

            assessment.setResultsReleasedAt(now);
            Assessment saved = assessmentRepository.saveAndFlush(assessment);
            return buildDetailResponse(saved, saved.getLockVersion());
        });
    }

    public void deleteAssessment(UUID id) {
        executeInTxWithDeadlockRetry(() -> {
            Assessment assessment = findByIdForUpdateOrThrow(id);
            if (assessment.getStatus() != AssessmentStatus.DRAFT) {
                throw new ConflictException(
                        ErrorCode.ASSESSMENT_INVALID_STATE,
                        "Only draft assessments can be deleted");
            }
            assessmentRepository.delete(assessment);
            assessmentRepository.flush();
            return null;
        });
    }

    private AssessmentResponse buildDetailResponse(Assessment assessment, long resolvedLockVersion) {
        List<AssessmentQuestionResponse> questions;
        boolean hasUnpublished = false;
        BigDecimal totalMarks = BigDecimal.ZERO;

        if (assessment.getStatus() == AssessmentStatus.DRAFT) {
            List<AssessmentDraftQuestionRow> rows = assessmentRepository.findDraftQuestions(assessment.getId());
            questions = new ArrayList<>(rows.size());
            for (AssessmentDraftQuestionRow row : rows) {
                boolean unpublishedWarning = row.mcqStatus() != McqStatus.PUBLISHED;
                if (unpublishedWarning) {
                    hasUnpublished = true;
                }
                totalMarks = totalMarks.add(row.marks());
                List<AssessmentOptionResponse> options = row.options().stream()
                        .map(opt -> new AssessmentOptionResponse(
                                opt.id(),
                                opt.optionOrder(),
                                markdownMediaService.expandForResponse(opt.labelMarkdown()),
                                opt.correct()))
                        .toList();
                questions.add(new AssessmentQuestionResponse(
                        row.questionId(),
                        row.mcqId(),
                        row.questionOrder(),
                        row.marks(),
                        row.negativeMarks(),
                        markdownMediaService.expandForResponse(row.promptMarkdown()),
                        markdownMediaService.expandForResponse(row.explanationMarkdown()),
                        row.difficulty(),
                        row.selectionMode(),
                        row.mcqStatus(),
                        unpublishedWarning,
                        options));
            }
        } else {
            List<AssessmentQuestionSnapshot> snapshots =
                    snapshotRepository.findWithOptionsByAssessmentIdOrderByQuestionOrderAsc(assessment.getId());
            questions = new ArrayList<>(snapshots.size());
            for (AssessmentQuestionSnapshot snap : snapshots) {
                totalMarks = totalMarks.add(snap.getMarks());
                List<AssessmentOptionResponse> options = snap.getOptions().stream()
                        .map(opt -> new AssessmentOptionResponse(
                                opt.getId(),
                                opt.getOptionOrder(),
                                markdownMediaService.expandForResponse(opt.getLabelMarkdown()),
                                opt.isCorrect()))
                        .toList();
                questions.add(new AssessmentQuestionResponse(
                        snap.getId(),
                        snap.getSourceMcqId(),
                        snap.getQuestionOrder(),
                        snap.getMarks(),
                        snap.getNegativeMarks(),
                        markdownMediaService.expandForResponse(snap.getPromptMarkdown()),
                        markdownMediaService.expandForResponse(snap.getExplanationMarkdown()),
                        snap.getDifficulty(),
                        snap.getSelectionMode(),
                        McqStatus.PUBLISHED,
                        false,
                        options));
            }
        }

        long activeInvitationCount = invitationRepository.countByAssessmentIdAndRevokedAtIsNull(assessment.getId());

        return new AssessmentResponse(
                assessment.getId(),
                assessment.getTitle(),
                assessment.getDescription(),
                assessment.getInstructionsMarkdown(),
                assessment.getStatus(),
                AssessmentWindowState.compute(assessment.getStartsAt(), assessment.getEndsAt(), Instant.now()),
                assessment.getDurationMinutes(),
                assessment.getStartsAt(),
                assessment.getEndsAt(),
                assessment.getPublishedAt(),
                assessment.getArchivedAt(),
                assessment.getStoppedAt(),
                assessment.getResultReleasePolicy(),
                assessment.getResultsReleaseAt(),
                assessment.getResultsReleasedAt(),
                resolvedLockVersion,
                hasUnpublished,
                activeInvitationCount,
                totalMarks,
                questions,
                assessment.getCreatedBy(),
                assessment.getCreatedAt(),
                assessment.getUpdatedAt());
    }

    private Assessment findOrThrow(UUID id) {
        return assessmentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Assessment not found"));
    }

    private Assessment findByIdForUpdateOrThrow(UUID id) {
        return assessmentRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Assessment not found"));
    }

    private static void verifyLockVersion(Assessment assessment, Long expectedVersion) {
        if (!Objects.equals(assessment.getLockVersion(), expectedVersion)) {
            throw new ConflictException(
                    ErrorCode.OPTIMISTIC_LOCK_CONFLICT,
                    "Assessment was modified by another request. Please refresh and try again.");
        }
    }

    private static void validateDraftSchedule(Instant startsAt, Instant endsAt, int durationMinutes) {
        if (durationMinutes < 1) {
            throw new IllegalArgumentException("Duration must be at least 1 minute");
        }
        if (startsAt != null && endsAt != null) {
            if (!startsAt.isBefore(endsAt)) {
                throw new IllegalArgumentException("Start time must be before end time");
            }
            if (Duration.between(startsAt, endsAt).toMinutes() < durationMinutes) {
                throw new IllegalArgumentException("Assessment window must be at least as long as duration");
            }
        }
    }

    private static void validatePublishSchedule(
            Instant startsAt,
            Instant endsAt,
            int durationMinutes,
            Instant now) {
        if (startsAt == null || endsAt == null) {
            throw new IllegalArgumentException("Start time and end time are required before publishing");
        }
        if (!endsAt.isAfter(now)) {
            throw new IllegalArgumentException("End time must be in the future");
        }
        validateDraftSchedule(startsAt, endsAt, durationMinutes);
    }

    private static void applyDraftScheduleAndRelease(
            Assessment assessment,
            String title,
            String description,
            String instructionsMarkdown,
            int durationMinutes,
            Instant startsAt,
            Instant endsAt,
            ResultReleasePolicy rawPolicy,
            Instant resultsReleaseAt) {
        validateDraftSchedule(startsAt, endsAt, durationMinutes);
        ResultReleasePolicy releasePolicy = resolvePolicy(rawPolicy);
        validateReleasePolicy(releasePolicy, resultsReleaseAt, endsAt);

        assessment.setTitle(title.trim());
        assessment.setDescription(trimToNull(description));
        assessment.setInstructionsMarkdown(trimToNullIfBlank(instructionsMarkdown));
        assessment.setDurationMinutes(durationMinutes);
        assessment.setStartsAt(startsAt);
        assessment.setEndsAt(endsAt);
        assessment.setResultReleasePolicy(releasePolicy);
        assessment.setResultsReleaseAt(resultsReleaseAt);
    }

    private static ResultReleasePolicy resolvePolicy(ResultReleasePolicy policy) {
        return policy != null ? policy : ResultReleasePolicy.AFTER_WINDOW_ENDS;
    }

    private static void validateReleasePolicy(
            ResultReleasePolicy policy,
            Instant resultsReleaseAt,
            Instant endsAt) {
        if (policy == ResultReleasePolicy.SCHEDULED_AT) {
            if (resultsReleaseAt == null) {
                throw new IllegalArgumentException(
                        "Result release timestamp is required when policy is SCHEDULED_AT");
            }
            if (endsAt != null && resultsReleaseAt.isBefore(endsAt)) {
                throw new IllegalArgumentException(
                        "Result release timestamp must not be earlier than assessment end time");
            }
        } else if (resultsReleaseAt != null) {
            throw new IllegalArgumentException(
                    "Custom result release timestamp is only allowed when policy is SCHEDULED_AT");
        }
    }

    private static List<DraftQuestionCommand> validateAndNormalizeQuestions(
            List<AssessmentQuestionItemRequest> items) {
        Set<UUID> seenMcqIds = new LinkedHashSet<>();
        List<DraftQuestionCommand> commands = new ArrayList<>(items.size());
        for (AssessmentQuestionItemRequest item : items) {
            if (!seenMcqIds.add(item.mcqId())) {
                throw new IllegalArgumentException("Duplicate MCQ in assessment questions: " + item.mcqId());
            }
            BigDecimal marks = item.marks() != null ? item.marks() : BigDecimal.ONE;
            BigDecimal negativeMarks = item.negativeMarks() != null ? item.negativeMarks() : BigDecimal.ZERO;
            if (marks.compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("Marks must be greater than zero");
            }
            if (negativeMarks.compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalArgumentException("Negative marks cannot be negative");
            }
            commands.add(new DraftQuestionCommand(item.mcqId(), marks, negativeMarks));
        }
        return commands;
    }

    private static List<String> collectMcqMarkdownFields(Mcq mcq) {
        List<String> fields = new ArrayList<>(2 + mcq.getOptions().size());
        fields.add(mcq.getPromptMarkdown());
        if (mcq.getExplanationMarkdown() != null) {
            fields.add(mcq.getExplanationMarkdown());
        }
        for (McqOption option : mcq.getOptions()) {
            fields.add(option.getLabelMarkdown());
        }
        return fields;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String trimToNullIfBlank(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value;
    }

    private <T> T executeInTxWithDeadlockRetry(Supplier<T> action) {
        if (transactionTemplate == null) {
            return action.get();
        }
        RuntimeException lastLockFailure = null;
        for (int attempt = 1; attempt <= MAX_DEADLOCK_RETRIES; attempt++) {
            AtomicBoolean startedNewTx = new AtomicBoolean(false);
            try {
                return transactionTemplate.execute(status -> {
                    startedNewTx.set(status.isNewTransaction());
                    return action.get();
                });
            } catch (RuntimeException ex) {
                if (!startedNewTx.get() || !isDeadlockOrLockFailure(ex) || attempt == MAX_DEADLOCK_RETRIES) {
                    throw ex;
                }
                lastLockFailure = ex;
            }
        }
        throw lastLockFailure;
    }

    private static boolean isDeadlockOrLockFailure(Throwable ex) {
        if (ex instanceof ObjectOptimisticLockingFailureException) {
            return false;
        }
        for (Throwable current = ex; current != null; current = current.getCause()) {
            if (current instanceof PessimisticLockingFailureException) {
                return true;
            }
            if (current instanceof SQLException sqlEx && "40P01".equals(sqlEx.getSQLState())) {
                return true;
            }
        }
        return false;
    }

    private static boolean isForeignKeyViolation(Throwable ex) {
        for (Throwable current = ex; current != null; current = current.getCause()) {
            if (current instanceof SQLException sqlEx && "23503".equals(sqlEx.getSQLState())) {
                return true;
            }
        }
        return false;
    }
}

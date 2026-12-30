package com.stackup.assessment_service.mcq.service;

import com.stackup.assessment_service.common.exception.ConflictException;
import com.stackup.assessment_service.common.exception.ErrorCode;
import com.stackup.assessment_service.common.exception.ResourceNotFoundException;
import com.stackup.assessment_service.mcq.dto.BulkMcqActionResponse;
import com.stackup.assessment_service.mcq.dto.BulkMcqIdsRequest;
import com.stackup.assessment_service.mcq.dto.BulkMcqStatusRequest;
import com.stackup.assessment_service.mcq.dto.BulkMcqTopicRequest;
import com.stackup.assessment_service.mcq.dto.CreateMcqRequest;
import com.stackup.assessment_service.mcq.dto.DuplicateMcqRequest;
import com.stackup.assessment_service.mcq.dto.McqOptionRequest;
import com.stackup.assessment_service.mcq.dto.McqOptionResponse;
import com.stackup.assessment_service.mcq.dto.McqPageResponse;
import com.stackup.assessment_service.mcq.dto.McqResponse;
import com.stackup.assessment_service.mcq.dto.McqSummaryResponse;
import com.stackup.assessment_service.mcq.dto.UpdateMcqRequest;
import com.stackup.assessment_service.mcq.dto.UpdateMcqStatusRequest;
import com.stackup.assessment_service.mcq.model.Mcq;
import com.stackup.assessment_service.mcq.model.McqDifficulty;
import com.stackup.assessment_service.mcq.model.McqOption;
import com.stackup.assessment_service.mcq.model.McqSelectionMode;
import com.stackup.assessment_service.mcq.model.McqStatus;
import com.stackup.assessment_service.mcq.repository.McqFilter;
import com.stackup.assessment_service.mcq.repository.McqMediaRefRepository;
import com.stackup.assessment_service.mcq.repository.McqRepository;
import com.stackup.assessment_service.mcq.repository.McqSummaryRow;
import com.stackup.assessment_service.media.service.MediaDeletionService;
import com.stackup.assessment_service.media.service.MediaStorageService;
import com.stackup.assessment_service.topic.model.Topic;
import com.stackup.assessment_service.topic.repository.TopicRepository;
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
import org.springframework.web.multipart.MultipartFile;

import java.sql.SQLException;
import java.util.ArrayList;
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
public class McqService {

    private static final int MAX_DEADLOCK_RETRIES = 3;

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "createdAt",
            "updatedAt",
            "difficulty",
            "status");

    private final McqRepository mcqRepository;
    private final McqMediaRefRepository mcqMediaRefRepository;
    private final TopicRepository topicRepository;
    private final MarkdownMediaService markdownMediaService;
    private final MediaStorageService mediaStorageService;
    private final MediaDeletionService mediaDeletionService;
    private final McqUsageGuard mcqUsageGuard;
    private final TransactionTemplate transactionTemplate;

    @Autowired
    public McqService(
            McqRepository mcqRepository,
            McqMediaRefRepository mcqMediaRefRepository,
            TopicRepository topicRepository,
            MarkdownMediaService markdownMediaService,
            MediaStorageService mediaStorageService,
            MediaDeletionService mediaDeletionService,
            McqUsageGuard mcqUsageGuard,
            PlatformTransactionManager transactionManager) {
        this.mcqRepository = mcqRepository;
        this.mcqMediaRefRepository = mcqMediaRefRepository;
        this.topicRepository = topicRepository;
        this.markdownMediaService = markdownMediaService;
        this.mediaStorageService = mediaStorageService;
        this.mediaDeletionService = mediaDeletionService;
        this.mcqUsageGuard = mcqUsageGuard;
        this.transactionTemplate = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
    }

    public McqService(
            McqRepository mcqRepository,
            McqMediaRefRepository mcqMediaRefRepository,
            TopicRepository topicRepository,
            MarkdownMediaService markdownMediaService,
            MediaStorageService mediaStorageService,
            McqUsageGuard mcqUsageGuard) {
        this(
                mcqRepository,
                mcqMediaRefRepository,
                topicRepository,
                markdownMediaService,
                mediaStorageService,
                null,
                mcqUsageGuard,
                null);
    }

    @Transactional(readOnly = true)
    public McqPageResponse listMcqs(
            int rawPage,
            int rawSize,
            String rawSearch,
            UUID topicId,
            McqDifficulty difficulty,
            McqStatus status,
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

        List<UUID> topicIds = topicId != null ? topicRepository.findTopicAndChildIds(topicId) : null;
        McqFilter filter = new McqFilter(topicIds, difficulty, status, rawSearch);

        Page<McqSummaryRow> result = mcqRepository.findSummaryPage(
                filter,
                PageRequest.of(page, size, Sort.by(direction, sortField)));

        List<McqSummaryResponse> items = result.getContent().stream()
                .map(row -> new McqSummaryResponse(
                        row.id(),
                        row.topicId(),
                        row.topicName(),
                        markdownMediaService.expandForResponse(row.promptMarkdown()),
                        row.difficulty(),
                        row.selectionMode(),
                        row.status(),
                        row.optionCount(),
                        row.lockVersion(),
                        mcqUsageGuard.isUsedInPublishedAssessment(row.id()),
                        row.createdAt(),
                        row.updatedAt()))
                .toList();

        return new McqPageResponse(
                items,
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages(),
                result.hasNext(),
                result.hasPrevious());
    }

    @Transactional(readOnly = true)
    public McqResponse getMcq(UUID id) {
        Mcq mcq = findMcqOrThrow(id);
        Topic topic = findTopicOrThrow(mcq.getTopicId());
        return toResponse(mcq, topic);
    }

    public McqResponse createMcq(
            CreateMcqRequest request,
            List<MultipartFile> images,
            UUID actorUserId) {
        return executeInTxWithDeadlockRetry(() -> {
            Topic topic = findTopicOrThrow(request.topicId());
            McqDifficulty difficulty = request.difficulty() != null ? request.difficulty() : McqDifficulty.MEDIUM;
            McqSelectionMode selectionMode = request.selectionMode() != null
                    ? request.selectionMode()
                    : McqSelectionMode.SINGLE;
            McqStatus status = request.status() != null ? request.status() : McqStatus.DRAFT;

            validateOptions(request.options(), selectionMode);

            ProcessedMarkdownResult processed = processAllMarkdownFields(
                    request.promptMarkdown(),
                    request.explanationMarkdown(),
                    request.options(),
                    images,
                    request.mediaManifest(),
                    actorUserId);

            Mcq mcq = new Mcq();
            mcq.setTopicId(topic.getId());
            mcq.setPromptMarkdown(processed.promptMarkdown());
            mcq.setExplanationMarkdown(processed.explanationMarkdown());
            mcq.setDifficulty(difficulty);
            mcq.setSelectionMode(selectionMode);
            mcq.setStatus(status);
            mcq.setCreatedBy(actorUserId);
            mcq.replaceOptions(buildOptionEntities(request.options(), processed.optionLabels()));

            Mcq saved = mcqRepository.saveAndFlush(mcq);
            mcqMediaRefRepository.replaceMediaRefs(saved.getId(), processed.referencedFileIds());
            return toResponse(saved, topic);
        });
    }

    public McqResponse updateMcq(
            UUID id,
            UpdateMcqRequest request,
            List<MultipartFile> images,
            UUID actorUserId) {
        return executeInTxWithDeadlockRetry(() -> {
            // Canonical lock order everywhere: lock MCQ row(s) first, then stored_files rows.
            lockSingleMcqOrThrow(id);

            Mcq mcq = findMcqOrThrow(id);
            if (!Objects.equals(mcq.getLockVersion(), request.lockVersion())) {
                throw new ConflictException(
                        ErrorCode.OPTIMISTIC_LOCK_CONFLICT,
                        "MCQ was modified by another request. Please refresh and try again.");
            }

            Topic topic = findTopicOrThrow(request.topicId());
            validateOptions(request.options(), request.selectionMode());

            Set<UUID> previousFileIds = mcqMediaRefRepository.findFileIdsByMcqId(id);
            List<String> rawFields = collectRawFields(
                    request.promptMarkdown(),
                    request.explanationMarkdown(),
                    request.options());
            Set<UUID> existingRequestedIds = markdownMediaService.extractExistingFileIds(rawFields);

            // Lock both removed and retained/reused existing file rows upfront in sorted order
            // so concurrent image swaps acquire locks after MCQ rows without deadlocking.
            Set<UUID> prelockIds = new TreeSet<>(previousFileIds);
            prelockIds.addAll(existingRequestedIds);
            if (!prelockIds.isEmpty()) {
                mediaStorageService.lockStoredFilesByIds(prelockIds);
            }

            ProcessedMarkdownResult processed = processAllMarkdownFields(
                    request.promptMarkdown(),
                    request.explanationMarkdown(),
                    request.options(),
                    images,
                    request.mediaManifest(),
                    actorUserId);

            // Flush option deletions before inserting replacement option_order values so unique constraint holds.
            mcq.getOptions().clear();
            mcqRepository.flush();

            mcq.setTopicId(topic.getId());
            mcq.setPromptMarkdown(processed.promptMarkdown());
            mcq.setExplanationMarkdown(processed.explanationMarkdown());
            mcq.setDifficulty(request.difficulty());
            mcq.setSelectionMode(request.selectionMode());
            mcq.setStatus(request.status());
            mcq.replaceOptions(buildOptionEntities(request.options(), processed.optionLabels()));

            Mcq saved = mcqRepository.saveAndFlush(mcq);
            mcqMediaRefRepository.replaceMediaRefs(saved.getId(), processed.referencedFileIds());

            if (mediaDeletionService != null && !previousFileIds.isEmpty()) {
                Set<UUID> removedFileIds = new TreeSet<>(previousFileIds);
                removedFileIds.removeAll(processed.referencedFileIds());
                if (!removedFileIds.isEmpty()) {
                    mediaDeletionService.deleteIfUnreferencedImmediately(removedFileIds);
                }
            }

            return toResponse(saved, topic);
        });
    }

    public McqResponse updateMcqStatus(UUID id, UpdateMcqStatusRequest request) {
        return executeInTxWithDeadlockRetry(() -> {
            lockSingleMcqOrThrow(id);

            Mcq mcq = findMcqOrThrow(id);
            if (!Objects.equals(mcq.getLockVersion(), request.lockVersion())) {
                throw new ConflictException(
                        ErrorCode.OPTIMISTIC_LOCK_CONFLICT,
                        "MCQ was modified by another request. Please refresh and try again.");
            }

            mcq.setStatus(request.status());
            Mcq saved = mcqRepository.saveAndFlush(mcq);
            Topic topic = findTopicOrThrow(saved.getTopicId());
            return toResponse(saved, topic);
        });
    }

    public McqResponse duplicateMcq(UUID id, DuplicateMcqRequest request, UUID actorUserId) {
        return executeInTxWithDeadlockRetry(() -> {
            lockSingleMcqOrThrow(id);
            Mcq source = findMcqOrThrow(id);
            UUID targetTopicId = request != null && request.topicId() != null
                    ? request.topicId()
                    : source.getTopicId();
            Topic targetTopic = findTopicOrThrow(targetTopicId);

            Mcq copy = new Mcq();
            copy.setTopicId(targetTopic.getId());
            copy.setPromptMarkdown(source.getPromptMarkdown());
            copy.setExplanationMarkdown(source.getExplanationMarkdown());
            copy.setDifficulty(source.getDifficulty());
            copy.setSelectionMode(source.getSelectionMode());
            copy.setStatus(McqStatus.DRAFT);
            copy.setCreatedBy(actorUserId);

            List<McqOption> copiedOptions = new ArrayList<>(source.getOptions().size());
            List<String> allFields = new ArrayList<>();
            allFields.add(source.getPromptMarkdown());
            if (source.getExplanationMarkdown() != null) {
                allFields.add(source.getExplanationMarkdown());
            }
            for (McqOption sourceOption : source.getOptions()) {
                McqOption optionCopy = new McqOption();
                optionCopy.setOptionOrder(sourceOption.getOptionOrder());
                optionCopy.setLabelMarkdown(sourceOption.getLabelMarkdown());
                optionCopy.setCorrect(sourceOption.isCorrect());
                copiedOptions.add(optionCopy);
                allFields.add(sourceOption.getLabelMarkdown());
            }
            copy.replaceOptions(copiedOptions);

            Set<UUID> referencedFileIds = markdownMediaService.extractReferencedFileIds(allFields);
            if (!referencedFileIds.isEmpty()) {
                Set<UUID> lockedIds = mediaStorageService.lockAndTouchExistingFileIds(referencedFileIds);
                for (UUID requiredId : referencedFileIds) {
                    if (!lockedIds.contains(requiredId)) {
                        throw new IllegalArgumentException("Referenced media file does not exist: " + requiredId);
                    }
                }
            }

            Mcq saved = mcqRepository.saveAndFlush(copy);
            if (!referencedFileIds.isEmpty()) {
                mcqMediaRefRepository.replaceMediaRefs(saved.getId(), referencedFileIds);
            }
            return toResponse(saved, targetTopic);
        });
    }

    public void deleteMcq(UUID id) {
        executeInTxWithDeadlockRetry(() -> {
            lockSingleMcqOrThrow(id);
            if (mcqUsageGuard.isUsedInAnyAssessment(id)) {
                throw new ConflictException(
                        ErrorCode.MCQ_IN_USE,
                        "MCQ is used in one or more assessments and cannot be deleted");
            }
            Mcq mcq = findMcqOrThrow(id);
            Set<UUID> candidateFileIds = mcqMediaRefRepository.findFileIdsByMcqId(id);
            try {
                mcqRepository.delete(mcq);
                mcqRepository.flush();
            } catch (DataIntegrityViolationException ex) {
                if (isForeignKeyViolation(ex)) {
                    throw new ConflictException(
                            ErrorCode.MCQ_IN_USE,
                            "MCQ is used in one or more assessments and cannot be deleted");
                }
                throw ex;
            }
            if (mediaDeletionService != null && !candidateFileIds.isEmpty()) {
                mediaDeletionService.deleteIfUnreferencedImmediately(candidateFileIds);
            }
            return null;
        });
    }

    public BulkMcqActionResponse bulkDelete(BulkMcqIdsRequest request) {
        return executeInTxWithDeadlockRetry(() -> {
            List<UUID> uniqueIds = deduplicateIds(request.ids());
            lockAllMcqsOrThrow(uniqueIds);
            List<Mcq> mcqs = findAllMcqsOrThrow(uniqueIds);
            if (mcqUsageGuard.isAnyUsedInAssessment(uniqueIds)) {
                throw new ConflictException(
                        ErrorCode.MCQ_IN_USE,
                        "One or more selected MCQs are used in assessments and cannot be deleted");
            }
            Set<UUID> candidateFileIds = mcqMediaRefRepository.findFileIdsByMcqIds(uniqueIds);
            try {
                mcqRepository.deleteAll(mcqs);
                mcqRepository.flush();
            } catch (DataIntegrityViolationException ex) {
                if (isForeignKeyViolation(ex)) {
                    throw new ConflictException(
                            ErrorCode.MCQ_IN_USE,
                            "One or more selected MCQs are used in assessments and cannot be deleted");
                }
                throw ex;
            }
            if (mediaDeletionService != null && !candidateFileIds.isEmpty()) {
                mediaDeletionService.deleteIfUnreferencedImmediately(candidateFileIds);
            }
            return new BulkMcqActionResponse(mcqs.size());
        });
    }

    public BulkMcqActionResponse bulkUpdateStatus(BulkMcqStatusRequest request) {
        return executeInTxWithDeadlockRetry(() -> {
            List<UUID> uniqueIds = deduplicateIds(request.ids());
            lockAllMcqsOrThrow(uniqueIds);
            List<Mcq> mcqs = findAllMcqsOrThrow(uniqueIds);
            for (Mcq mcq : mcqs) {
                mcq.setStatus(request.status());
            }
            mcqRepository.saveAllAndFlush(mcqs);
            return new BulkMcqActionResponse(mcqs.size());
        });
    }

    public BulkMcqActionResponse bulkUpdateTopic(BulkMcqTopicRequest request) {
        return executeInTxWithDeadlockRetry(() -> {
            List<UUID> uniqueIds = deduplicateIds(request.ids());
            lockAllMcqsOrThrow(uniqueIds);
            List<Mcq> mcqs = findAllMcqsOrThrow(uniqueIds);
            Topic targetTopic = findTopicOrThrow(request.topicId());
            for (Mcq mcq : mcqs) {
                mcq.setTopicId(targetTopic.getId());
            }
            mcqRepository.saveAllAndFlush(mcqs);
            return new BulkMcqActionResponse(mcqs.size());
        });
    }

    private List<String> collectRawFields(
            String promptMarkdown,
            String explanationMarkdown,
            List<McqOptionRequest> options) {
        List<String> rawFields = new ArrayList<>(2 + options.size());
        rawFields.add(promptMarkdown);
        rawFields.add(explanationMarkdown);
        for (McqOptionRequest option : options) {
            rawFields.add(option.labelMarkdown());
        }
        return rawFields;
    }

    private ProcessedMarkdownResult processAllMarkdownFields(
            String promptMarkdown,
            String explanationMarkdown,
            List<McqOptionRequest> options,
            List<MultipartFile> images,
            Map<String, String> mediaManifest,
            UUID actorUserId) {
        List<String> rawFields = collectRawFields(promptMarkdown, explanationMarkdown, options);

        MarkdownMediaService.ProcessedMarkdownResult processed = markdownMediaService.processForStorage(
                rawFields,
                images,
                mediaManifest,
                actorUserId);

        List<String> rewritten = processed.rewrittenFields();
        String rewrittenPrompt = rewritten.get(0);
        String rewrittenExplanation = rewritten.get(1);
        if (rewrittenExplanation != null && rewrittenExplanation.isBlank()) {
            rewrittenExplanation = null;
        }
        List<String> rewrittenOptions = rewritten.subList(2, rewritten.size());

        return new ProcessedMarkdownResult(
                rewrittenPrompt,
                rewrittenExplanation,
                rewrittenOptions,
                processed.referencedFileIds());
    }

    private void validateOptions(List<McqOptionRequest> options, McqSelectionMode mode) {
        long correctCount = options.stream().filter(McqOptionRequest::correct).count();
        if (mode == McqSelectionMode.SINGLE && correctCount != 1) {
            throw new IllegalArgumentException("SINGLE selection MCQs must have exactly one correct option");
        }
        if (mode == McqSelectionMode.MULTI && correctCount < 1) {
            throw new IllegalArgumentException("MULTI selection MCQs must have at least one correct option");
        }
    }

    private static List<McqOption> buildOptionEntities(
            List<McqOptionRequest> requests,
            List<String> rewrittenLabels) {
        List<McqOption> entities = new ArrayList<>(requests.size());
        for (int i = 0; i < requests.size(); i++) {
            McqOption option = new McqOption();
            option.setOptionOrder(i);
            option.setLabelMarkdown(rewrittenLabels.get(i));
            option.setCorrect(requests.get(i).correct());
            entities.add(option);
        }
        return entities;
    }

    private List<Mcq> findAllMcqsOrThrow(List<UUID> ids) {
        List<Mcq> found = mcqRepository.findAllById(ids);
        if (found.size() != ids.size()) {
            throw new ResourceNotFoundException("One or more MCQs were not found");
        }
        return found;
    }

    private void lockSingleMcqOrThrow(UUID id) {
        if (mcqRepository.lockByIdsForUpdate(List.of(id)).isEmpty()) {
            throw new ResourceNotFoundException("MCQ not found");
        }
    }

    private void lockAllMcqsOrThrow(List<UUID> ids) {
        if (ids.isEmpty()) {
            return;
        }
        if (mcqRepository.lockByIdsForUpdate(ids).size() != ids.size()) {
            throw new ResourceNotFoundException("One or more MCQs were not found");
        }
    }

    private static boolean isForeignKeyViolation(Throwable ex) {
        for (Throwable current = ex; current != null; current = current.getCause()) {
            if (current instanceof SQLException sqlEx && "23503".equals(sqlEx.getSQLState())) {
                return true;
            }
        }
        return false;
    }

    private static List<UUID> deduplicateIds(List<UUID> ids) {
        return List.copyOf(new LinkedHashSet<>(ids));
    }

    private Mcq findMcqOrThrow(UUID id) {
        return mcqRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("MCQ not found"));
    }

    private Topic findTopicOrThrow(UUID id) {
        return topicRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Topic not found"));
    }

    private McqResponse toResponse(Mcq mcq, Topic topic) {
        List<McqOptionResponse> optionResponses = mcq.getOptions().stream()
                .map(opt -> new McqOptionResponse(
                        opt.getId(),
                        opt.getOptionOrder(),
                        markdownMediaService.expandForResponse(opt.getLabelMarkdown()),
                        opt.isCorrect()))
                .toList();

        return new McqResponse(
                mcq.getId(),
                mcq.getTopicId(),
                topic.getName(),
                topic.getParentId(),
                markdownMediaService.expandForResponse(mcq.getPromptMarkdown()),
                markdownMediaService.expandForResponse(mcq.getExplanationMarkdown()),
                mcq.getDifficulty(),
                mcq.getSelectionMode(),
                mcq.getStatus(),
                optionResponses,
                mcq.getLockVersion(),
                mcqUsageGuard.isUsedInPublishedAssessment(mcq.getId()),
                mcq.getCreatedBy(),
                mcq.getCreatedAt(),
                mcq.getUpdatedAt());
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

    private record ProcessedMarkdownResult(
            String promptMarkdown,
            String explanationMarkdown,
            List<String> optionLabels,
            Set<UUID> referencedFileIds
    ) {
    }
}

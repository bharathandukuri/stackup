package com.stackup.assessment_service.attempt.service;

import com.stackup.assessment_service.assessment.model.AssessmentOptionSnapshot;
import com.stackup.assessment_service.assessment.model.AssessmentQuestionSnapshot;
import com.stackup.assessment_service.assessment.repository.AssessmentQuestionSnapshotRepository;
import com.stackup.assessment_service.attempt.dto.SanitizedAssessmentPaper;
import com.stackup.assessment_service.attempt.dto.SanitizedAssessmentPaper.SanitizedOption;
import com.stackup.assessment_service.attempt.dto.SanitizedAssessmentPaper.SanitizedQuestion;
import com.stackup.assessment_service.attempt.model.QuestionType;
import com.stackup.assessment_service.common.redis.RedisService;
import com.stackup.assessment_service.mcq.service.MarkdownMediaService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.Assert;

import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class AssessmentPaperCacheService {

    private static final Logger log = LoggerFactory.getLogger(AssessmentPaperCacheService.class);
    private static final String KEY_PREFIX = "attempt:paper:";
    private static final Duration PAPER_TTL = Duration.ofHours(6);

    private final RedisService redisService;
    private final AssessmentQuestionSnapshotRepository snapshotRepository;
    private final MarkdownMediaService markdownMediaService;

    public AssessmentPaperCacheService(
            RedisService redisService,
            AssessmentQuestionSnapshotRepository snapshotRepository,
            MarkdownMediaService markdownMediaService) {
        this.redisService = redisService;
        this.snapshotRepository = snapshotRepository;
        this.markdownMediaService = markdownMediaService;
    }

    public static String cacheKey(UUID assessmentId, Instant publishedAt) {
        Assert.notNull(assessmentId, "assessmentId must not be null");
        Assert.notNull(publishedAt, "publishedAt must not be null");
        return KEY_PREFIX + assessmentId + ":" + DateTimeFormatter.ISO_INSTANT.format(publishedAt);
    }

    public SanitizedAssessmentPaper getPaper(UUID assessmentId, Instant publishedAt) {
        String key = cacheKey(assessmentId, publishedAt);

        try {
            Optional<SanitizedAssessmentPaper> cached = redisService.get(key, SanitizedAssessmentPaper.class);
            if (cached.isPresent()) {
                return cached.get();
            }
        } catch (RuntimeException ex) {
            log.warn("Redis read failed for paper cache key {}; falling back to PostgreSQL: {}", key, ex.getMessage());
        }

        SanitizedAssessmentPaper paper = loadFromDatabase(assessmentId, publishedAt);

        try {
            redisService.set(key, paper, PAPER_TTL);
        } catch (RuntimeException ex) {
            log.warn("Redis write failed for paper cache key {}; continuing without caching: {}", key, ex.getMessage());
        }

        return paper;
    }

    private SanitizedAssessmentPaper loadFromDatabase(UUID assessmentId, Instant publishedAt) {
        List<AssessmentQuestionSnapshot> snapshots =
                snapshotRepository.findWithOptionsByAssessmentIdOrderByQuestionOrderAsc(assessmentId);

        List<SanitizedQuestion> questions = snapshots.stream()
                .map(snap -> {
                    List<SanitizedOption> options = snap.getOptions().stream()
                            .sorted(Comparator.comparingInt(AssessmentOptionSnapshot::getOptionOrder))
                            .map(opt -> new SanitizedOption(
                                    opt.getId(),
                                    opt.getOptionOrder(),
                                    markdownMediaService.expandForResponse(opt.getLabelMarkdown())))
                            .toList();
                    return new SanitizedQuestion(
                            snap.getId(),
                            snap.getQuestionOrder(),
                            QuestionType.MCQ,
                            snap.getMarks(),
                            snap.getNegativeMarks(),
                            markdownMediaService.expandForResponse(snap.getPromptMarkdown()),
                            snap.getDifficulty(),
                            snap.getSelectionMode(),
                            options);
                })
                .toList();

        return new SanitizedAssessmentPaper(assessmentId, publishedAt, questions);
    }
}

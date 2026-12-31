package com.stackup.assessment_service.attempt.service;

import com.stackup.assessment_service.assessment.dto.AssessmentActionRequest;
import com.stackup.assessment_service.assessment.dto.AssessmentQuestionItemRequest;
import com.stackup.assessment_service.assessment.dto.AssessmentResponse;
import com.stackup.assessment_service.assessment.dto.CreateAssessmentRequest;
import com.stackup.assessment_service.assessment.dto.ReplaceAssessmentQuestionsRequest;
import com.stackup.assessment_service.assessment.repository.AssessmentQuestionSnapshotRepository;
import com.stackup.assessment_service.assessment.service.AssessmentService;
import com.stackup.assessment_service.attempt.dto.SanitizedAssessmentPaper;
import com.stackup.assessment_service.common.redis.RedisService;
import com.stackup.assessment_service.mcq.model.Mcq;
import com.stackup.assessment_service.mcq.model.McqDifficulty;
import com.stackup.assessment_service.mcq.model.McqOption;
import com.stackup.assessment_service.mcq.model.McqSelectionMode;
import com.stackup.assessment_service.mcq.model.McqStatus;
import com.stackup.assessment_service.mcq.repository.McqRepository;
import com.stackup.assessment_service.mcq.service.MarkdownMediaService;
import com.stackup.assessment_service.testsupport.AbstractIntegrationTest;
import com.stackup.assessment_service.topic.model.Topic;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.RedisConnectionFailureException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AssessmentPaperCacheIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private AssessmentService assessmentService;

    @Autowired
    private AssessmentPaperCacheService paperCacheService;

    @Autowired
    private AssessmentQuestionSnapshotRepository snapshotRepository;

    @Autowired
    private MarkdownMediaService markdownMediaService;

    @Autowired
    private McqRepository mcqRepository;

    @Test
    void cachesSanitizedPaperWithoutAnswersOrExplanationsAndNeverServesOldVersionAfterRepublish() {
        User admin = createAdmin("paper-cache-admin@example.com");
        UUID topicId = saveTopic("Cache Topic");
        UUID mcq1Id = saveMcq(topicId, "V1 Question Prompt", "SECRET_EXPLANATION_V1");
        UUID mcq2Id = saveMcq(topicId, "V2 Question Prompt", "SECRET_EXPLANATION_V2");

        Instant now = Instant.now();
        AssessmentResponse draft = assessmentService.createAssessment(
                new CreateAssessmentRequest(
                        "Cache Test", "Desc", "Rules", 30,
                        now.minus(1, ChronoUnit.HOURS), now.plus(4, ChronoUnit.HOURS)),
                admin.getId());
        AssessmentResponse withQ1 = assessmentService.replaceQuestions(
                draft.id(),
                new ReplaceAssessmentQuestionsRequest(
                        draft.lockVersion(),
                        List.of(new AssessmentQuestionItemRequest(mcq1Id, new BigDecimal("2.00"), new BigDecimal("0.50")))));
        AssessmentResponse publishedV1 = assessmentService.publishAssessment(
                withQ1.id(), new AssessmentActionRequest(withQ1.lockVersion()));

        SanitizedAssessmentPaper paperV1 = paperCacheService.getPaper(publishedV1.id(), publishedV1.publishedAt());
        assertThat(paperV1.questions()).hasSize(1);
        assertThat(paperV1.questions().getFirst().promptMarkdown()).isEqualTo("V1 Question Prompt");

        // Inspect raw serialized JSON stored in Redis directly
        String keyV1 = AssessmentPaperCacheService.cacheKey(publishedV1.id(), publishedV1.publishedAt());
        String rawJson = stringRedisTemplate.opsForValue().get(keyV1);
        assertThat(rawJson).isNotBlank();
        assertThat(rawJson)
                .doesNotContain("correct")
                .doesNotContain("isCorrect")
                .doesNotContain("explanation")
                .doesNotContain("SECRET_EXPLANATION_V1");

        // Unpublish -> replace question -> republish v2: must never serve cached v1 paper
        AssessmentResponse unpublished = assessmentService.unpublishAssessment(
                publishedV1.id(), new AssessmentActionRequest(publishedV1.lockVersion()));
        AssessmentResponse withQ2 = assessmentService.replaceQuestions(
                unpublished.id(),
                new ReplaceAssessmentQuestionsRequest(
                        unpublished.lockVersion(),
                        List.of(new AssessmentQuestionItemRequest(mcq2Id, new BigDecimal("3.00"), BigDecimal.ZERO))));
        AssessmentResponse publishedV2 = assessmentService.publishAssessment(
                withQ2.id(), new AssessmentActionRequest(withQ2.lockVersion()));

        assertThat(publishedV2.publishedAt()).isNotEqualTo(publishedV1.publishedAt());

        SanitizedAssessmentPaper paperV2 = paperCacheService.getPaper(publishedV2.id(), publishedV2.publishedAt());
        assertThat(paperV2.questions()).hasSize(1);
        assertThat(paperV2.questions().getFirst().promptMarkdown()).isEqualTo("V2 Question Prompt");
    }

    @Test
    void fallsBackToDatabaseWhenRedisIsDown() {
        User admin = createAdmin("paper-fallback-admin@example.com");
        UUID topicId = saveTopic("Fallback Topic");
        UUID mcqId = saveMcq(topicId, "DB Fallback Prompt", "Hidden explanation");

        Instant now = Instant.now();
        AssessmentResponse draft = assessmentService.createAssessment(
                new CreateAssessmentRequest(
                        "Fallback Test", null, null, 20,
                        now.minus(1, ChronoUnit.HOURS), now.plus(4, ChronoUnit.HOURS)),
                admin.getId());
        AssessmentResponse withQ = assessmentService.replaceQuestions(
                draft.id(),
                new ReplaceAssessmentQuestionsRequest(
                        draft.lockVersion(),
                        List.of(new AssessmentQuestionItemRequest(mcqId, BigDecimal.ONE, BigDecimal.ZERO))));
        AssessmentResponse published = assessmentService.publishAssessment(
                withQ.id(), new AssessmentActionRequest(withQ.lockVersion()));

        RedisService failingRedis = mock(RedisService.class);
        when(failingRedis.get(anyString(), any(Class.class)))
                .thenThrow(new RedisConnectionFailureException("Redis unavailable"));
        doThrow(new RedisConnectionFailureException("Redis unavailable"))
                .when(failingRedis).set(anyString(), any(), any());

        AssessmentPaperCacheService resilientService = new AssessmentPaperCacheService(
                failingRedis, snapshotRepository, markdownMediaService);

        SanitizedAssessmentPaper paper = resilientService.getPaper(published.id(), published.publishedAt());
        assertThat(paper.questions()).hasSize(1);
        assertThat(paper.questions().getFirst().promptMarkdown()).isEqualTo("DB Fallback Prompt");
        assertThat(paper.questions().getFirst().options()).hasSize(2);
    }

    @Test
    void coalescesConcurrentColdCacheMissesSoDatabaseIsQueriedOnce() throws Exception {
        User admin = createAdmin("paper-stampede-admin@example.com");
        UUID topicId = saveTopic("Stampede Topic");
        UUID mcqId = saveMcq(topicId, "Stampede Prompt", "Hidden");

        Instant now = Instant.now();
        AssessmentResponse draft = assessmentService.createAssessment(
                new CreateAssessmentRequest(
                        "Stampede Test", null, null, 20,
                        now.minus(1, ChronoUnit.HOURS), now.plus(4, ChronoUnit.HOURS)),
                admin.getId());
        AssessmentResponse withQ = assessmentService.replaceQuestions(
                draft.id(),
                new ReplaceAssessmentQuestionsRequest(
                        draft.lockVersion(),
                        List.of(new AssessmentQuestionItemRequest(mcqId, BigDecimal.ONE, BigDecimal.ZERO))));
        AssessmentResponse published = assessmentService.publishAssessment(
                withQ.id(), new AssessmentActionRequest(withQ.lockVersion()));

        AssessmentQuestionSnapshotRepository delegatingRepo = mock(AssessmentQuestionSnapshotRepository.class);
        AtomicInteger dbCalls = new AtomicInteger();
        when(delegatingRepo.findWithOptionsByAssessmentIdOrderByQuestionOrderAsc(published.id()))
                .thenAnswer(invocation -> {
                    dbCalls.incrementAndGet();
                    Thread.sleep(30);
                    return snapshotRepository.findWithOptionsByAssessmentIdOrderByQuestionOrderAsc(
                            invocation.getArgument(0));
                });

        @SuppressWarnings("unchecked")
        RedisService mockRedis = mock(RedisService.class);
        // Use a real in-memory cache map to simulate Redis get/set deterministically under concurrency
        java.util.concurrent.ConcurrentHashMap<String, SanitizedAssessmentPaper> store =
                new java.util.concurrent.ConcurrentHashMap<>();
        doAnswer(inv -> java.util.Optional.ofNullable(store.get(inv.getArgument(0))))
                .when(mockRedis).get(anyString(), any(Class.class));
        doAnswer(inv -> {
            store.put(inv.getArgument(0), inv.getArgument(1));
            return null;
        }).when(mockRedis).set(anyString(), any(), any());

        AssessmentPaperCacheService coalescingService = new AssessmentPaperCacheService(
                mockRedis, delegatingRepo, markdownMediaService);

        int threads = 20;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            List<Future<SanitizedAssessmentPaper>> futures = new ArrayList<>(threads);
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return coalescingService.getPaper(published.id(), published.publishedAt());
                }));
            }
            ready.await();
            go.countDown();
            for (Future<SanitizedAssessmentPaper> f : futures) {
                assertThat(f.get().questions()).hasSize(1);
            }
        }

        assertThat(dbCalls.get()).isEqualTo(1);
    }

    @Test
    void coalescesConcurrentRequestsIntoOneDatabaseLoadWhenRedisIsDown() throws Exception {
        User admin = createAdmin("paper-redis-down-admin@example.com");
        UUID topicId = saveTopic("Redis Down Stampede Topic");
        UUID mcqId = saveMcq(topicId, "Redis Down Prompt", "Hidden");

        Instant now = Instant.now();
        AssessmentResponse draft = assessmentService.createAssessment(
                new CreateAssessmentRequest(
                        "Redis Down Stampede Test", null, null, 20,
                        now.minus(1, ChronoUnit.HOURS), now.plus(4, ChronoUnit.HOURS)),
                admin.getId());
        AssessmentResponse withQ = assessmentService.replaceQuestions(
                draft.id(),
                new ReplaceAssessmentQuestionsRequest(
                        draft.lockVersion(),
                        List.of(new AssessmentQuestionItemRequest(mcqId, BigDecimal.ONE, BigDecimal.ZERO))));
        AssessmentResponse published = assessmentService.publishAssessment(
                withQ.id(), new AssessmentActionRequest(withQ.lockVersion()));

        AssessmentQuestionSnapshotRepository delegatingRepo = mock(AssessmentQuestionSnapshotRepository.class);
        AtomicInteger dbCalls = new AtomicInteger();
        when(delegatingRepo.findWithOptionsByAssessmentIdOrderByQuestionOrderAsc(published.id()))
                .thenAnswer(invocation -> {
                    dbCalls.incrementAndGet();
                    Thread.sleep(50);
                    return snapshotRepository.findWithOptionsByAssessmentIdOrderByQuestionOrderAsc(
                            invocation.getArgument(0));
                });

        @SuppressWarnings("unchecked")
        RedisService failingRedis = mock(RedisService.class);
        when(failingRedis.get(anyString(), any(Class.class)))
                .thenThrow(new RedisConnectionFailureException("Redis unavailable"));
        doThrow(new RedisConnectionFailureException("Redis unavailable"))
                .when(failingRedis).set(anyString(), any(), any());

        AssessmentPaperCacheService resilientCoalescingService = new AssessmentPaperCacheService(
                failingRedis, delegatingRepo, markdownMediaService);

        int threads = 20;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            List<Future<SanitizedAssessmentPaper>> futures = new ArrayList<>(threads);
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return resilientCoalescingService.getPaper(published.id(), published.publishedAt());
                }));
            }
            ready.await();
            go.countDown();
            for (Future<SanitizedAssessmentPaper> f : futures) {
                assertThat(f.get().questions()).hasSize(1);
            }
        }

        assertThat(dbCalls.get()).isEqualTo(1);
    }

    private User createAdmin(String email) {
        User user = new User();
        user.setEmail(email);
        user.setFullName("Paper Admin");
        user.setPasswordHash("hashed");
        user.setRole(Role.ADMIN);
        user.setEmailVerified(true);
        user.setEnabled(true);
        return userRepository.saveAndFlush(user);
    }

    private UUID saveTopic(String name) {
        Topic topic = new Topic();
        topic.setName(name);
        topic.setSlug(UUID.randomUUID().toString());
        return topicRepository.saveAndFlush(topic).getId();
    }

    private UUID saveMcq(UUID topicId, String prompt, String explanation) {
        Mcq mcq = new Mcq();
        mcq.setTopicId(topicId);
        mcq.setPromptMarkdown(prompt);
        mcq.setExplanationMarkdown(explanation);
        mcq.setDifficulty(McqDifficulty.EASY);
        mcq.setSelectionMode(McqSelectionMode.SINGLE);
        mcq.setStatus(McqStatus.PUBLISHED);
        McqOption o1 = new McqOption();
        o1.setOptionOrder(0);
        o1.setLabelMarkdown("True");
        o1.setCorrect(true);
        McqOption o2 = new McqOption();
        o2.setOptionOrder(1);
        o2.setLabelMarkdown("False");
        o2.setCorrect(false);
        mcq.replaceOptions(List.of(o1, o2));
        return mcqRepository.saveAndFlush(mcq).getId();
    }
}

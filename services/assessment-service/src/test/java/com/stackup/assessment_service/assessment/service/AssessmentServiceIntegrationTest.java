package com.stackup.assessment_service.assessment.service;

import com.stackup.assessment_service.assessment.dto.AssessmentActionRequest;
import com.stackup.assessment_service.assessment.dto.AssessmentQuestionItemRequest;
import com.stackup.assessment_service.assessment.dto.AssessmentResponse;
import com.stackup.assessment_service.assessment.dto.CreateAssessmentRequest;
import com.stackup.assessment_service.assessment.dto.ReplaceAssessmentQuestionsRequest;
import com.stackup.assessment_service.assessment.dto.UpdateAssessmentRequest;
import com.stackup.assessment_service.assessment.model.AssessmentStatus;
import com.stackup.assessment_service.common.exception.ConflictException;
import com.stackup.assessment_service.common.exception.ErrorCode;
import com.stackup.assessment_service.mcq.dto.BulkMcqIdsRequest;
import com.stackup.assessment_service.mcq.dto.CreateMcqRequest;
import com.stackup.assessment_service.mcq.dto.McqOptionRequest;
import com.stackup.assessment_service.mcq.dto.McqResponse;
import com.stackup.assessment_service.mcq.dto.UpdateMcqRequest;
import com.stackup.assessment_service.mcq.dto.UpdateMcqStatusRequest;
import com.stackup.assessment_service.mcq.model.McqDifficulty;
import com.stackup.assessment_service.mcq.model.McqSelectionMode;
import com.stackup.assessment_service.mcq.model.McqStatus;
import com.stackup.assessment_service.mcq.repository.McqMediaRefRepository;
import com.stackup.assessment_service.mcq.repository.McqRepository;
import com.stackup.assessment_service.mcq.service.McqService;
import com.stackup.assessment_service.media.repository.StoredFileRepository;
import com.stackup.assessment_service.testsupport.AbstractIntegrationTest;
import com.stackup.assessment_service.topic.model.Topic;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

class AssessmentServiceIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private AssessmentService assessmentService;

    @Autowired
    private McqService mcqService;

    @Autowired
    private McqRepository mcqRepository;

    @Autowired
    private McqMediaRefRepository mcqMediaRefRepository;

    @Autowired
    private StoredFileRepository storedFileRepository;

    @MockitoBean
    private AssessmentAttemptGuard attemptGuard;

    @Test
    void authoringPublishingSnapshotIsolationAndUnpublishLifecycleWork() throws Exception {
        UUID topicId = saveTopic("Graphs");
        McqResponse draftMcq = createMcq(topicId, "Draft MCQ", McqStatus.DRAFT, null);
        McqResponse pubMcq = createMcqWithOptions(
                topicId,
                "Original Prompt",
                List.of(new McqOptionRequest("Original A", true), new McqOptionRequest("Original B", false)),
                McqStatus.PUBLISHED);

        // Draft can be created without dates
        AssessmentResponse created = assessmentService.createAssessment(
                new CreateAssessmentRequest("Graphs Quiz", "Desc", "No calculators", 30, null, null),
                null);
        assertThat(created.status()).isEqualTo(AssessmentStatus.DRAFT);
        assertThat(created.instructionsMarkdown()).isEqualTo("No calculators");

        // Cannot add DRAFT MCQ to assessment
        assertThatThrownBy(() -> assessmentService.replaceQuestions(
                created.id(),
                new ReplaceAssessmentQuestionsRequest(
                        created.lockVersion(),
                        List.of(new AssessmentQuestionItemRequest(draftMcq.id(), BigDecimal.ONE, BigDecimal.ZERO)))))
                .isInstanceOf(ConflictException.class)
                .extracting(ex -> ((ConflictException) ex).getErrorCode())
                .isEqualTo(ErrorCode.MCQ_NOT_PUBLISHED);

        // Add PUBLISHED MCQ -> live edits reflect in draft
        AssessmentResponse withQ = assessmentService.replaceQuestions(
                created.id(),
                new ReplaceAssessmentQuestionsRequest(
                        created.lockVersion(),
                        List.of(new AssessmentQuestionItemRequest(pubMcq.id(), new BigDecimal("2.00"), new BigDecimal("0.50")))));
        assertThat(withQ.lockVersion()).isEqualTo(1L);

        McqResponse updatedMcq = mcqService.updateMcq(
                pubMcq.id(),
                new UpdateMcqRequest(
                        topicId,
                        "Updated Live Prompt",
                        null,
                        List.of(new McqOptionRequest("Live A", true), new McqOptionRequest("Live B", false)),
                        McqDifficulty.MEDIUM,
                        McqSelectionMode.SINGLE,
                        McqStatus.PUBLISHED,
                        Map.of(),
                        pubMcq.lockVersion()),
                List.of(),
                null);
        AssessmentResponse draftDetail = assessmentService.getAssessment(created.id());
        assertThat(draftDetail.questions().getFirst().promptMarkdown()).isEqualTo("Updated Live Prompt");

        // Archiving or unpublishing the MCQ is allowed, flagged in draft, and blocks publish
        mcqService.updateMcqStatus(pubMcq.id(), new UpdateMcqStatusRequest(McqStatus.ARCHIVED, updatedMcq.lockVersion()));
        AssessmentResponse flaggedDraft = assessmentService.getAssessment(created.id());
        assertThat(flaggedDraft.hasUnpublishedQuestions()).isTrue();
        assertThat(flaggedDraft.questions().getFirst().unpublishedWarning()).isTrue();

        Instant futureStart = Instant.now().plus(1, ChronoUnit.HOURS);
        Instant futureEnd = futureStart.plus(2, ChronoUnit.HOURS);
        AssessmentResponse scheduled = assessmentService.updateAssessment(
                created.id(),
                new UpdateAssessmentRequest("Graphs Quiz", "Desc", "No calculators", 30, futureStart, futureEnd, flaggedDraft.lockVersion()));

        assertThatThrownBy(() -> assessmentService.publishAssessment(
                scheduled.id(),
                new AssessmentActionRequest(scheduled.lockVersion())))
                .isInstanceOf(ConflictException.class)
                .extracting(ex -> ((ConflictException) ex).getErrorCode())
                .isEqualTo(ErrorCode.MCQ_NOT_PUBLISHED);

        // Re-publish source MCQ and publish assessment -> freezes snapshot
        McqResponse republished = mcqService.updateMcqStatus(pubMcq.id(), new UpdateMcqStatusRequest(McqStatus.PUBLISHED, updatedMcq.lockVersion() + 1));
        AssessmentResponse published = assessmentService.publishAssessment(
                scheduled.id(),
                new AssessmentActionRequest(scheduled.lockVersion()));
        assertThat(published.status()).isEqualTo(AssessmentStatus.PUBLISHED);
        assertThat(published.questions().getFirst().promptMarkdown()).isEqualTo("Updated Live Prompt");
        assertThat(published.questions().getFirst().negativeMarks()).isEqualByComparingTo("0.50");

        // Later MCQ edit & archive do NOT affect published snapshot
        mcqService.updateMcq(
                pubMcq.id(),
                new UpdateMcqRequest(
                        topicId,
                        "After Publish Edit",
                        null,
                        List.of(new McqOptionRequest("After A", true), new McqOptionRequest("After B", false)),
                        McqDifficulty.HARD,
                        McqSelectionMode.SINGLE,
                        McqStatus.ARCHIVED,
                        Map.of(),
                        republished.lockVersion()),
                List.of(),
                null);
        assertThat(assessmentService.getAssessment(published.id()).questions().getFirst().promptMarkdown())
                .isEqualTo("Updated Live Prompt");

        // Published assessment is frozen and cannot be deleted
        assertThatThrownBy(() -> assessmentService.updateAssessment(
                published.id(),
                new UpdateAssessmentRequest("New Title", null, null, 30, futureStart, futureEnd, published.lockVersion())))
                .isInstanceOf(ConflictException.class)
                .extracting(ex -> ((ConflictException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ASSESSMENT_NOT_EDITABLE);
        assertThatThrownBy(() -> assessmentService.deleteAssessment(published.id()))
                .isInstanceOf(ConflictException.class);

        // Deleting MCQ used in assessment is blocked (single & bulk)
        assertThatThrownBy(() -> mcqService.deleteMcq(pubMcq.id()))
                .isInstanceOf(ConflictException.class)
                .extracting(ex -> ((ConflictException) ex).getErrorCode())
                .isEqualTo(ErrorCode.MCQ_IN_USE);
        assertThatThrownBy(() -> mcqService.bulkDelete(new BulkMcqIdsRequest(List.of(pubMcq.id()))))
                .isInstanceOf(ConflictException.class)
                .extracting(ex -> ((ConflictException) ex).getErrorCode())
                .isEqualTo(ErrorCode.MCQ_IN_USE);

        // Attempt guard blocks unpublish with 409
        when(attemptGuard.hasAttempts(published.id())).thenReturn(true);
        assertThatThrownBy(() -> assessmentService.unpublishAssessment(
                published.id(),
                new AssessmentActionRequest(published.lockVersion())))
                .isInstanceOf(ConflictException.class)
                .extracting(ex -> ((ConflictException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ASSESSMENT_IN_USE);

        // When 0 attempts, unpublish returns to DRAFT and archive freezes ARCHIVED
        when(attemptGuard.hasAttempts(published.id())).thenReturn(false);
        AssessmentResponse unpublished = assessmentService.unpublishAssessment(
                published.id(),
                new AssessmentActionRequest(published.lockVersion()));
        assertThat(unpublished.status()).isEqualTo(AssessmentStatus.DRAFT);

        mcqService.updateMcqStatus(pubMcq.id(), new UpdateMcqStatusRequest(McqStatus.PUBLISHED, republished.lockVersion() + 1));
        AssessmentResponse republishedAssessment = assessmentService.publishAssessment(
                unpublished.id(),
                new AssessmentActionRequest(unpublished.lockVersion()));
        AssessmentResponse archived = assessmentService.archiveAssessment(
                republishedAssessment.id(),
                new AssessmentActionRequest(republishedAssessment.lockVersion()));
        assertThat(archived.status()).isEqualTo(AssessmentStatus.ARCHIVED);

        // Can delete DRAFT assessments
        AssessmentResponse disposable = assessmentService.createAssessment(
                new CreateAssessmentRequest("Disposable", null, null, 15, null, null),
                null);
        assessmentService.deleteAssessment(disposable.id());
        assertThatThrownBy(() -> assessmentService.getAssessment(disposable.id()))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void unpublishReleasesOnlyImagesNothingElseUses() throws Exception {
        UUID topicId = saveTopic("Snapshot Media");
        McqResponse sharedMcq = createMcq(topicId, "Shared ![s](upload://ks)", McqStatus.PUBLISHED, validPng(20, 20, Color.RED));
        McqResponse exclMcq = createMcq(topicId, "Exclusive ![e](upload://ke)", McqStatus.PUBLISHED, validPng(24, 24, Color.BLUE));

        UUID sharedFileId = mcqMediaRefRepository.findFileIdsByMcqId(sharedMcq.id()).iterator().next();
        UUID exclFileId = mcqMediaRefRepository.findFileIdsByMcqId(exclMcq.id()).iterator().next();
        Path sharedDisk = Path.of(mediaProperties.storageDir(), storedFileRepository.findById(sharedFileId).orElseThrow().getStorageKey());
        Path exclDisk = Path.of(mediaProperties.storageDir(), storedFileRepository.findById(exclFileId).orElseThrow().getStorageKey());

        Instant start = Instant.now().plus(1, ChronoUnit.HOURS);
        AssessmentResponse a = assessmentService.createAssessment(
                new CreateAssessmentRequest("Media Snap", null, null, 30, start, start.plus(2, ChronoUnit.HOURS)),
                null);
        AssessmentResponse withQs = assessmentService.replaceQuestions(
                a.id(),
                new ReplaceAssessmentQuestionsRequest(
                        a.lockVersion(),
                        List.of(
                                new AssessmentQuestionItemRequest(sharedMcq.id(), BigDecimal.ONE, BigDecimal.ZERO),
                                new AssessmentQuestionItemRequest(exclMcq.id(), BigDecimal.ONE, BigDecimal.ZERO))));
        AssessmentResponse published = assessmentService.publishAssessment(
                withQs.id(),
                new AssessmentActionRequest(withQs.lockVersion()));

        // Edit exclMcq to drop exclFileId: exclFileId must STILL survive on disk/DB because published snapshot holds it!
        mcqService.updateMcq(
                exclMcq.id(),
                new UpdateMcqRequest(
                        topicId,
                        "No image left",
                        null,
                        List.of(new McqOptionRequest("A", true), new McqOptionRequest("B", false)),
                        McqDifficulty.MEDIUM,
                        McqSelectionMode.SINGLE,
                        McqStatus.PUBLISHED,
                        Map.of(),
                        exclMcq.lockVersion()),
                List.of(),
                null);
        assertThat(storedFileRepository.findById(exclFileId)).isPresent();
        assertThat(Files.isRegularFile(exclDisk)).isTrue();

        // Now unpublish: exclFileId (used by nothing else) is deleted immediately, while sharedFileId (used by sharedMcq) survives!
        when(attemptGuard.hasAttempts(published.id())).thenReturn(false);
        assessmentService.unpublishAssessment(published.id(), new AssessmentActionRequest(published.lockVersion()));

        assertThat(storedFileRepository.findById(exclFileId)).isEmpty();
        assertThat(Files.isRegularFile(exclDisk)).isFalse();
        assertThat(storedFileRepository.findById(sharedFileId)).isPresent();
        assertThat(Files.isRegularFile(sharedDisk)).isTrue();
    }

    @Test
    void concurrentPublishWhileSourceMcqEditedOrUnpublishedProducesConsistentSnapshotOrConflict() throws Exception {
        UUID topicId = saveTopic("Concurrency Publish vs Edit");
        McqResponse mcq = createMcqWithOptions(
                topicId,
                "V1 Prompt",
                List.of(new McqOptionRequest("V1 Opt A", true), new McqOptionRequest("V1 Opt B", false)),
                McqStatus.PUBLISHED);

        Instant start = Instant.now().plus(1, ChronoUnit.HOURS);
        AssessmentResponse draft = assessmentService.createAssessment(
                new CreateAssessmentRequest("Concurrent Snap", null, null, 30, start, start.plus(2, ChronoUnit.HOURS)),
                null);
        AssessmentResponse withQ = assessmentService.replaceQuestions(
                draft.id(),
                new ReplaceAssessmentQuestionsRequest(
                        draft.lockVersion(),
                        List.of(new AssessmentQuestionItemRequest(mcq.id(), BigDecimal.ONE, BigDecimal.ZERO))));

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<Boolean> publishFuture = pool.submit(awaitAndRun(ready, go, () -> {
                assessmentService.publishAssessment(withQ.id(), new AssessmentActionRequest(withQ.lockVersion()));
                return true;
            }));
            Future<McqResponse> editFuture = pool.submit(awaitAndRun(ready, go, () -> mcqService.updateMcq(
                    mcq.id(),
                    new UpdateMcqRequest(
                            topicId,
                            "V2 Prompt",
                            null,
                            List.of(new McqOptionRequest("V2 Opt A", true), new McqOptionRequest("V2 Opt B", false)),
                            McqDifficulty.MEDIUM,
                            McqSelectionMode.SINGLE,
                            McqStatus.DRAFT,
                            Map.of(),
                            mcq.lockVersion()),
                    List.of(),
                    null)));

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();

            McqResponse edited = editFuture.get(15, TimeUnit.SECONDS);
            assertThat(edited.status()).isEqualTo(McqStatus.DRAFT);

            try {
                publishFuture.get(15, TimeUnit.SECONDS);
                // Publish won lock before edit -> snapshot must have complete V1 prompt & V1 options (never mixed V1/V2)
                AssessmentResponse published = assessmentService.getAssessment(withQ.id());
                assertThat(published.status()).isEqualTo(AssessmentStatus.PUBLISHED);
                assertThat(published.questions().getFirst().promptMarkdown()).isEqualTo("V1 Prompt");
                assertThat(published.questions().getFirst().options())
                        .extracting(o -> o.labelMarkdown())
                        .containsExactly("V1 Opt A", "V1 Opt B");
            } catch (Exception ex) {
                // Edit won lock before publish and set status to DRAFT -> publish must return 409 MCQ_NOT_PUBLISHED
                assertThat(ex.getCause()).isInstanceOf(ConflictException.class);
                assertThat(((ConflictException) ex.getCause()).getErrorCode()).isEqualTo(ErrorCode.MCQ_NOT_PUBLISHED);
            }
        }
    }

    @Test
    void concurrentDeleteMcqWhileAddedToAssessmentReturns409Not500() throws Exception {
        UUID topicId = saveTopic("Concurrent Delete vs Add");
        McqResponse mcq = createMcq(topicId, "Target MCQ", McqStatus.PUBLISHED, null);
        AssessmentResponse draft = assessmentService.createAssessment(
                new CreateAssessmentRequest("Race Draft", null, null, 20, null, null),
                null);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<Throwable> addErrFuture = pool.submit(awaitAndRunCatching(ready, go, () ->
                    assessmentService.replaceQuestions(
                            draft.id(),
                            new ReplaceAssessmentQuestionsRequest(
                                    draft.lockVersion(),
                                    List.of(new AssessmentQuestionItemRequest(mcq.id(), BigDecimal.ONE, BigDecimal.ZERO))))));
            Future<Throwable> deleteErrFuture = pool.submit(awaitAndRunCatching(ready, go, () ->
                    mcqService.deleteMcq(mcq.id())));

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();

            Throwable addErr = addErrFuture.get(15, TimeUnit.SECONDS);
            Throwable delErr = deleteErrFuture.get(15, TimeUnit.SECONDS);

            // Exactly one succeeds and the loser receives ConflictException (409), never a 500
            if (addErr == null) {
                assertThat(delErr).isInstanceOf(ConflictException.class);
                assertThat(mcqRepository.findById(mcq.id())).isPresent();
            } else {
                assertThat(delErr).isNull();
                assertThat(addErr).isInstanceOf(ConflictException.class);
                assertThat(mcqRepository.findById(mcq.id())).isEmpty();
            }
        }
    }

    @Test
    void concurrentDoublePublishOfSameAssessmentOneSucceedsOtherGets409() throws Exception {
        UUID topicId = saveTopic("Concurrent Double Publish");
        McqResponse mcq = createMcq(topicId, "Double Publish Q", McqStatus.PUBLISHED, null);
        Instant start = Instant.now().plus(1, ChronoUnit.HOURS);
        AssessmentResponse draft = assessmentService.createAssessment(
                new CreateAssessmentRequest("Double Pub", null, null, 30, start, start.plus(2, ChronoUnit.HOURS)),
                null);
        AssessmentResponse withQ = assessmentService.replaceQuestions(
                draft.id(),
                new ReplaceAssessmentQuestionsRequest(
                        draft.lockVersion(),
                        List.of(new AssessmentQuestionItemRequest(mcq.id(), BigDecimal.ONE, BigDecimal.ZERO))));

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<Throwable> f1 = pool.submit(awaitAndRunCatching(ready, go, () ->
                    assessmentService.publishAssessment(withQ.id(), new AssessmentActionRequest(withQ.lockVersion()))));
            Future<Throwable> f2 = pool.submit(awaitAndRunCatching(ready, go, () ->
                    assessmentService.publishAssessment(withQ.id(), new AssessmentActionRequest(withQ.lockVersion()))));

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();

            Throwable e1 = f1.get(15, TimeUnit.SECONDS);
            Throwable e2 = f2.get(15, TimeUnit.SECONDS);

            assertThat(List.of(e1 == null, e2 == null)).containsExactlyInAnyOrder(true, false);
            Throwable conflict = e1 != null ? e1 : e2;
            assertThat(conflict).isInstanceOf(ConflictException.class);
            assertThat(assessmentService.getAssessment(withQ.id()).status()).isEqualTo(AssessmentStatus.PUBLISHED);
        }
    }

    @Test
    void concurrentQuestionListUpdatesWithSameLockVersionOneSucceedsOtherGets409() throws Exception {
        UUID topicId = saveTopic("Concurrent Question Updates");
        McqResponse q1 = createMcq(topicId, "Q1", McqStatus.PUBLISHED, null);
        McqResponse q2 = createMcq(topicId, "Q2", McqStatus.PUBLISHED, null);
        AssessmentResponse draft = assessmentService.createAssessment(
                new CreateAssessmentRequest("Concurrent Questions", null, null, 25, null, null),
                null);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<Throwable> f1 = pool.submit(awaitAndRunCatching(ready, go, () ->
                    assessmentService.replaceQuestions(
                            draft.id(),
                            new ReplaceAssessmentQuestionsRequest(
                                    draft.lockVersion(),
                                    List.of(new AssessmentQuestionItemRequest(q1.id(), BigDecimal.ONE, BigDecimal.ZERO))))));
            Future<Throwable> f2 = pool.submit(awaitAndRunCatching(ready, go, () ->
                    assessmentService.replaceQuestions(
                            draft.id(),
                            new ReplaceAssessmentQuestionsRequest(
                                    draft.lockVersion(),
                                    List.of(new AssessmentQuestionItemRequest(q2.id(), BigDecimal.ONE, BigDecimal.ZERO))))));

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();

            Throwable e1 = f1.get(15, TimeUnit.SECONDS);
            Throwable e2 = f2.get(15, TimeUnit.SECONDS);

            assertThat(List.of(e1 == null, e2 == null)).containsExactlyInAnyOrder(true, false);
            Throwable conflict = e1 != null ? e1 : e2;
            assertThat(conflict).isInstanceOf(ConflictException.class);
            assertThat(((ConflictException) conflict).getErrorCode()).isEqualTo(ErrorCode.OPTIMISTIC_LOCK_CONFLICT);
            assertThat(assessmentService.getAssessment(draft.id()).lockVersion()).isEqualTo(1L);
        }
    }

    private static <T> Callable<T> awaitAndRun(CountDownLatch ready, CountDownLatch go, Callable<T> task) {
        return () -> {
            ready.countDown();
            if (!go.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Barrier timeout");
            }
            return task.call();
        };
    }

    private static Callable<Throwable> awaitAndRunCatching(CountDownLatch ready, CountDownLatch go, Runnable task) {
        return () -> {
            ready.countDown();
            if (!go.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Barrier timeout");
            }
            try {
                task.run();
                return null;
            } catch (Throwable t) {
                return t;
            }
        };
    }

    private UUID saveTopic(String name) {
        Topic t = new Topic();
        t.setName(name);
        t.setSlug(name.toLowerCase().replace(' ', '-') + "-" + UUID.randomUUID().toString().substring(0, 6));
        t.setDepth((short) 0);
        t.setDisplayOrder(0);
        return topicRepository.saveAndFlush(t).getId();
    }

    private McqResponse createMcq(UUID topicId, String prompt, McqStatus status, byte[] png) {
        Map<String, String> manifest = Map.of();
        List<org.springframework.web.multipart.MultipartFile> files = List.of();
        if (png != null) {
            String key = prompt.contains("upload://ke") ? "ke" : "ks";
            manifest = Map.of(key, key + ".png");
            files = List.of(new MockMultipartFile("images", key + ".png", "image/png", png));
        }
        return mcqService.createMcq(
                new CreateMcqRequest(
                        topicId,
                        prompt,
                        null,
                        List.of(new McqOptionRequest("A", true), new McqOptionRequest("B", false)),
                        McqDifficulty.MEDIUM,
                        McqSelectionMode.SINGLE,
                        status,
                        manifest),
                files,
                null);
    }

    private McqResponse createMcqWithOptions(
            UUID topicId,
            String prompt,
            List<McqOptionRequest> options,
            McqStatus status) {
        return mcqService.createMcq(
                new CreateMcqRequest(
                        topicId,
                        prompt,
                        null,
                        options,
                        McqDifficulty.MEDIUM,
                        McqSelectionMode.SINGLE,
                        status,
                        Map.of()),
                List.of(),
                null);
    }

    private static byte[] validPng(int width, int height, Color color) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(color);
        g.fillRect(0, 0, width, height);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }
}

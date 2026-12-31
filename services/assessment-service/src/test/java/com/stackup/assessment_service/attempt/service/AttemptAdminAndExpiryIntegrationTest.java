package com.stackup.assessment_service.attempt.service;

import com.stackup.assessment_service.assessment.dto.AssessmentActionRequest;
import com.stackup.assessment_service.assessment.dto.AssessmentQuestionItemRequest;
import com.stackup.assessment_service.assessment.dto.AssessmentResponse;
import com.stackup.assessment_service.assessment.dto.CreateAssessmentRequest;
import com.stackup.assessment_service.assessment.dto.ReplaceAssessmentQuestionsRequest;
import com.stackup.assessment_service.assessment.repository.AssessmentQuestionSnapshotRepository;
import com.stackup.assessment_service.assessment.repository.AssessmentRepository;
import com.stackup.assessment_service.assessment.service.AssessmentService;
import com.stackup.assessment_service.attempt.dto.AdminAttemptActionResult;
import com.stackup.assessment_service.attempt.dto.AttemptSessionResponse;
import com.stackup.assessment_service.attempt.dto.AttemptSubmitResponse;
import com.stackup.assessment_service.attempt.dto.SaveAnswerResult;
import com.stackup.assessment_service.attempt.dto.StopAssessmentResult;
import com.stackup.assessment_service.attempt.model.Attempt;
import com.stackup.assessment_service.attempt.model.AttemptStatus;
import com.stackup.assessment_service.attempt.model.QuestionType;
import com.stackup.assessment_service.attempt.repository.AssessmentInvitationRepository;
import com.stackup.assessment_service.attempt.repository.AssessmentStopMarkerRepository;
import com.stackup.assessment_service.attempt.repository.AttemptAnswerRepository;
import com.stackup.assessment_service.attempt.repository.AttemptRepository;
import com.stackup.assessment_service.attempt.service.AssessmentStopRecoveryJob.StopRecoveryResult;
import com.stackup.assessment_service.attempt.service.AttemptExpiryJob.ExpiryBatchResult;
import com.stackup.assessment_service.common.exception.ConflictException;
import com.stackup.assessment_service.common.exception.ErrorCode;
import com.stackup.assessment_service.mcq.model.Mcq;
import com.stackup.assessment_service.mcq.model.McqDifficulty;
import com.stackup.assessment_service.mcq.model.McqOption;
import com.stackup.assessment_service.mcq.model.McqSelectionMode;
import com.stackup.assessment_service.mcq.model.McqStatus;
import com.stackup.assessment_service.mcq.repository.McqRepository;
import com.stackup.assessment_service.testsupport.AbstractIntegrationTest;
import com.stackup.assessment_service.topic.model.Topic;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

class AttemptAdminAndExpiryIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private AssessmentService assessmentService;

    @Autowired
    private AssessmentRepository assessmentRepository;

    @Autowired
    private AssessmentInvitationService invitationService;

    @Autowired
    private AssessmentInvitationRepository invitationRepository;

    @Autowired
    private AssessmentStopMarkerRepository stopMarkerRepository;

    @Autowired
    private AssessmentQuestionSnapshotRepository snapshotRepository;

    @Autowired
    private AttemptRepository attemptRepository;

    @Autowired
    private AttemptAnswerRepository attemptAnswerRepository;

    @Autowired
    private AttemptScoringService scoringService;

    @Autowired
    private AssessmentPaperCacheService paperCacheService;

    @Autowired
    private McqRepository mcqRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private AttemptService newAttemptService(MutableClock clock) {
        return new AttemptService(
                userRepository,
                assessmentRepository,
                invitationRepository,
                stopMarkerRepository,
                snapshotRepository,
                attemptRepository,
                attemptAnswerRepository,
                scoringService,
                paperCacheService,
                objectMapper,
                clock,
                transactionManager);
    }

    @Test
    void stopAssessmentIsNotStarvedByContinuousSavesAndBlocksSubsequentSavesAndStarts() throws Exception {
        Instant baseTime = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        MutableClock clock = new MutableClock(baseTime);
        AttemptService attemptService = newAttemptService(clock);

        User admin = createUser("stop-starve-admin@example.com", Role.ADMIN);
        int candidateCount = 6;
        List<User> candidates = new ArrayList<>();
        List<String> emails = new ArrayList<>();
        for (int i = 0; i < candidateCount; i++) {
            User c = createUser("stop-starve-c" + i + "@example.com", Role.CANDIDATE);
            candidates.add(c);
            emails.add(c.getEmail());
        }
        User lateCandidate = createUser("stop-starve-late@example.com", Role.CANDIDATE);
        emails.add(lateCandidate.getEmail());

        AssessmentResponse published = createAndPublish(
                admin.getId(), "Stop Starvation Quiz", 30,
                baseTime.minusSeconds(60), baseTime.plusSeconds(3600));
        invitationService.inviteCandidates(published.id(), emails, admin.getId());

        List<AttemptSessionResponse> sessions = new ArrayList<>();
        for (User c : candidates) {
            sessions.add(attemptService.startAttempt(c.getId(), published.id()));
        }

        // One candidate submits BEFORE stop so we verify they are not re-scored/overwritten
        AttemptSessionResponse preSubmitted = sessions.getFirst();
        var q1 = preSubmitted.paper().questions().getFirst();
        UUID correctOptId = q1.options().getFirst().optionSnapshotId();
        UUID wrongOptId = q1.options().get(1).optionSnapshotId();
        String correctPayload = "{\"selectedOptionIds\":[\"" + correctOptId + "\"]}";
        String wrongPayload = "{\"selectedOptionIds\":[\"" + wrongOptId + "\"]}";

        attemptService.saveAnswer(
                candidates.getFirst().getId(), preSubmitted.attemptId(), q1.questionSnapshotId(),
                preSubmitted.sessionId(), 1L, QuestionType.MCQ, objectMapper.readTree(correctPayload));
        AttemptSubmitResponse preSubmitRes = attemptService.submitAttempt(
                candidates.getFirst().getId(), preSubmitted.attemptId(), preSubmitted.sessionId());
        assertThat(preSubmitRes.status()).isEqualTo(AttemptStatus.SUBMITTED);

        // Remaining 5 candidates save continuously across multiple threads
        AtomicBoolean keepSaving = new AtomicBoolean(true);
        AtomicInteger activeSaveWorkersReady = new AtomicInteger(0);
        CountDownLatch allWorkersStartedSaving = new CountDownLatch(candidateCount - 1);
        List<Future<?>> saveLoops = new ArrayList<>();

        try (ExecutorService savePool = Executors.newFixedThreadPool(candidateCount - 1);
             ExecutorService adminPool = Executors.newSingleThreadExecutor()) {
            for (int i = 1; i < candidateCount; i++) {
                final int idx = i;
                final AttemptSessionResponse s = sessions.get(idx);
                final User c = candidates.get(idx);
                saveLoops.add(savePool.submit(() -> {
                    AtomicLong seq = new AtomicLong(1);
                    while (keepSaving.get()) {
                        try {
                            String payload = (seq.get() % 2 == 0) ? correctPayload : wrongPayload;
                            attemptService.saveAnswer(
                                    c.getId(), s.attemptId(), q1.questionSnapshotId(),
                                    s.sessionId(), seq.getAndIncrement(), QuestionType.MCQ,
                                    objectMapper.readTree(payload));
                            if (activeSaveWorkersReady.getAndIncrement() < candidateCount - 1) {
                                allWorkersStartedSaving.countDown();
                            }
                        } catch (ConflictException ex) {
                            if (ex.getErrorCode() == ErrorCode.ASSESSMENT_STOPPED) {
                                break;
                            }
                            throw ex;
                        }
                    }
                    return null;
                }));
            }

            assertThat(allWorkersStartedSaving.await(10, TimeUnit.SECONDS)).isTrue();

            StopAssessmentResult stopResult = adminPool.submit(() ->
                    attemptService.stopAssessment(published.id(), admin.getId(), published.lockVersion()))
                    .get(10, TimeUnit.SECONDS);

            keepSaving.set(false);
            for (Future<?> f : saveLoops) {
                f.get(10, TimeUnit.SECONDS);
            }

            assertThat(stopResult.stoppedAttemptCount()).isEqualTo(candidateCount - 1);
            assertThat(stopResult.stoppedAt()).isNotNull();
        }

        // After stop returns: no save or start can succeed
        AttemptSessionResponse stoppedSession = sessions.get(1);
        assertThatThrownBy(() -> attemptService.saveAnswer(
                candidates.get(1).getId(), stoppedSession.attemptId(), q1.questionSnapshotId(),
                stoppedSession.sessionId(), 99999L, QuestionType.MCQ, objectMapper.readTree(correctPayload)))
                .isInstanceOf(ConflictException.class)
                .extracting(ex -> ((ConflictException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ASSESSMENT_STOPPED);

        assertThatThrownBy(() -> attemptService.startAttempt(lateCandidate.getId(), published.id()))
                .isInstanceOf(ConflictException.class)
                .extracting(ex -> ((ConflictException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ASSESSMENT_STOPPED);

        // Pre-submitted stays SUBMITTED; all others are STOPPED and scored
        Attempt preAttempt = attemptRepository.findById(preSubmitted.attemptId()).orElseThrow();
        assertThat(preAttempt.getStatus()).isEqualTo(AttemptStatus.SUBMITTED);
        assertThat(preAttempt.getScore()).isEqualByComparingTo("2.00");

        for (int i = 1; i < candidateCount; i++) {
            Attempt a = attemptRepository.findById(sessions.get(i).attemptId()).orElseThrow();
            assertThat(a.getStatus()).isEqualTo(AttemptStatus.STOPPED);
            assertThat(a.getActiveSessionId()).isNull();
            assertThat(a.getFinalizedAt()).isNotNull();
            assertThat(a.getScore()).isNotNull();
            assertThat(a.getMaxScore()).isEqualByComparingTo("2.00");
        }
    }

    @Test
    void removeCandidatePreservesAnswersAndAuditFieldsAndResetAllowsRestart() {
        Instant baseTime = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        MutableClock clock = new MutableClock(baseTime);
        AttemptService attemptService = newAttemptService(clock);

        User admin = createUser("remove-reset-admin@example.com", Role.ADMIN);
        User candidate = createUser("remove-reset-cand@example.com", Role.CANDIDATE);

        AssessmentResponse published = createAndPublish(
                admin.getId(), "Remove Reset Quiz", 30,
                baseTime.minusSeconds(60), baseTime.plusSeconds(3600));
        invitationService.inviteCandidates(published.id(), List.of(candidate.getEmail()), admin.getId());

        AttemptSessionResponse session1 = attemptService.startAttempt(candidate.getId(), published.id());
        var q1 = session1.paper().questions().getFirst();
        UUID correctOptId = q1.options().getFirst().optionSnapshotId();

        attemptService.saveAnswer(
                candidate.getId(), session1.attemptId(), q1.questionSnapshotId(),
                session1.sessionId(), 1L, QuestionType.MCQ,
                objectMapper.readTree("{\"selectedOptionIds\":[\"" + correctOptId + "\"]}"));

        clock.setInstant(baseTime.plusSeconds(120));
        AdminAttemptActionResult removed = attemptService.removeCandidate(
                published.id(), session1.attemptId(), admin.getId(), "  Tab switching violation  ");

        assertThat(removed.status()).isEqualTo(AttemptStatus.TERMINATED);
        assertThat(removed.terminatedBy()).isEqualTo(admin.getId());
        assertThat(removed.terminatedAt()).isEqualTo(baseTime.plusSeconds(120));
        assertThat(removed.terminationReason()).isEqualTo("Tab switching violation");
        assertThat(removed.score()).isEqualByComparingTo("2.00");

        // Answers are preserved on the terminated attempt
        assertThat(attemptAnswerRepository.findByAttemptId(session1.attemptId())).hasSize(1);

        // Candidate cannot save or resume
        assertThatThrownBy(() -> attemptService.saveAnswer(
                candidate.getId(), session1.attemptId(), q1.questionSnapshotId(),
                session1.sessionId(), 2L, QuestionType.MCQ,
                objectMapper.readTree("{\"selectedOptionIds\":[]}")))
                .isInstanceOf(ConflictException.class)
                .extracting(ex -> ((ConflictException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ATTEMPT_TERMINATED);

        assertThatThrownBy(() -> attemptService.resumeAttempt(candidate.getId(), session1.attemptId()))
                .isInstanceOf(ConflictException.class)
                .extracting(ex -> ((ConflictException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ATTEMPT_TERMINATED);

        // Reset keeps old attempt (with termination reason & answers) and allows starting again
        clock.setInstant(baseTime.plusSeconds(180));
        AdminAttemptActionResult reset = attemptService.resetAttempt(published.id(), session1.attemptId(), admin.getId());
        assertThat(reset.status()).isEqualTo(AttemptStatus.RESET);
        assertThat(reset.resetBy()).isEqualTo(admin.getId());
        assertThat(reset.resetAt()).isEqualTo(baseTime.plusSeconds(180));
        assertThat(reset.terminationReason()).isEqualTo("Tab switching violation");

        Attempt oldAttempt = attemptRepository.findById(session1.attemptId()).orElseThrow();
        assertThat(oldAttempt.getStatus()).isEqualTo(AttemptStatus.RESET);
        assertThat(attemptAnswerRepository.findByAttemptId(oldAttempt.getId())).hasSize(1);

        AttemptSessionResponse session2 = attemptService.startAttempt(candidate.getId(), published.id());
        assertThat(session2.attemptId()).isNotEqualTo(session1.attemptId());
        Attempt newAttempt = attemptRepository.findById(session2.attemptId()).orElseThrow();
        assertThat(newAttempt.getAttemptNumber()).isEqualTo(2);
        assertThat(newAttempt.getStatus()).isEqualTo(AttemptStatus.IN_PROGRESS);
    }

    @Test
    void expiryJobProcessesSmallBatchesSafelyAcrossTwoInstancesAndIsolatesFailures() throws Exception {
        Instant baseTime = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        MutableClock clock = new MutableClock(baseTime);
        AttemptService attemptService = newAttemptService(clock);

        User admin = createUser("exp-job-admin@example.com", Role.ADMIN);
        List<User> candidates = new ArrayList<>();
        List<String> emails = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            User c = createUser("exp-job-c" + i + "@example.com", Role.CANDIDATE);
            candidates.add(c);
            emails.add(c.getEmail());
        }

        AssessmentResponse published = createAndPublish(
                admin.getId(), "Expiry Batch Quiz", 10,
                baseTime.minusSeconds(60), baseTime.plusSeconds(7200));
        invitationService.inviteCandidates(published.id(), emails, admin.getId());

        // Start 3 candidates at t=0 (deadlineAt = baseTime + 600s)
        List<AttemptSessionResponse> overdueSessions = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            AttemptSessionResponse s = attemptService.startAttempt(candidates.get(i).getId(), published.id());
            var q1 = s.paper().questions().getFirst();
            attemptService.saveAnswer(
                    candidates.get(i).getId(), s.attemptId(), q1.questionSnapshotId(),
                    s.sessionId(), 1L, QuestionType.MCQ,
                    objectMapper.readTree("{\"selectedOptionIds\":[\"" + q1.options().getFirst().optionSnapshotId() + "\"]}"));
            overdueSessions.add(s);
        }

        // Start candidate 3 at t=+603s (at t=+606s, within 5s grace!)
        clock.setInstant(baseTime.plusSeconds(603));
        AttemptSessionResponse withinGraceSession = attemptService.startAttempt(candidates.get(3).getId(), published.id());

        // Start candidate 4 at t=+606s (active, not expired)
        clock.setInstant(baseTime.plusSeconds(606));
        AttemptSessionResponse activeSession = attemptService.startAttempt(candidates.get(4).getId(), published.id());

        // Move clock to baseTime + 606s (first 3 are 6s past deadlineAt, i.e., past 5s grace)
        AttemptExpiryJob job1 = new AttemptExpiryJob(attemptRepository, attemptService, clock, 2);
        AttemptExpiryJob job2 = new AttemptExpiryJob(attemptRepository, attemptService, clock, 2);

        // Two instances running concurrently on small batches of 2
        CountDownLatch gate = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<ExpiryBatchResult> f1 = pool.submit(() -> {
                gate.await();
                return job1.runExpiryPass();
            });
            Future<ExpiryBatchResult> f2 = pool.submit(() -> {
                gate.await();
                return job2.runExpiryPass();
            });
            gate.countDown();
            ExpiryBatchResult r1 = f1.get(10, TimeUnit.SECONDS);
            ExpiryBatchResult r2 = f2.get(10, TimeUnit.SECONDS);
            assertThat(r1.expiredCount() + r2.expiredCount()).isEqualTo(3);
            assertThat(r1.failedCount() + r2.failedCount()).isZero();
        }

        for (AttemptSessionResponse s : overdueSessions) {
            Attempt a = attemptRepository.findById(s.attemptId()).orElseThrow();
            assertThat(a.getStatus()).isEqualTo(AttemptStatus.EXPIRED);
            assertThat(a.getScore()).isEqualByComparingTo("2.00");
        }
        assertThat(attemptRepository.findById(withinGraceSession.attemptId()).orElseThrow().getStatus())
                .isEqualTo(AttemptStatus.IN_PROGRESS);
        assertThat(attemptRepository.findById(activeSession.attemptId()).orElseThrow().getStatus())
                .isEqualTo(AttemptStatus.IN_PROGRESS);

        // One failing attempt in a batch must not block the rest
        clock.setInstant(activeSession.deadlineAt().plusSeconds(10));
        AttemptService flakyService = mock(AttemptService.class);
        UUID failingId = withinGraceSession.attemptId();
        doAnswer(inv -> {
            UUID id = inv.getArgument(0);
            if (id.equals(failingId)) {
                throw new IllegalStateException("Simulated failure on first attempt");
            }
            return attemptService.expireAttemptIfPastGrace(id);
        }).when(flakyService).expireAttemptIfPastGrace(any());

        AttemptExpiryJob isolatedJob = new AttemptExpiryJob(attemptRepository, flakyService, clock, 10);
        ExpiryBatchResult isolatedResult = isolatedJob.processNextBatch();
        assertThat(isolatedResult.candidateCount()).isEqualTo(2);
        assertThat(isolatedResult.failedCount()).isEqualTo(1);
        assertThat(isolatedResult.expiredCount()).isEqualTo(1);
        assertThat(attemptRepository.findById(activeSession.attemptId()).orElseThrow().getStatus())
                .isEqualTo(AttemptStatus.EXPIRED);
    }

    @Test
    void stoppedAssessmentCannotBeUnpublishedWithOrWithoutAttemptsWhileUnstoppedCanRepublish() {
        Instant baseTime = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        MutableClock clock = new MutableClock(baseTime);
        AttemptService attemptService = newAttemptService(clock);

        User admin = createUser("stop-unpub-admin@example.com", Role.ADMIN);
        User cand = createUser("stop-unpub-cand@example.com", Role.CANDIDATE);

        // 1. Stopped assessment WITHOUT attempts -> 409 ASSESSMENT_STOPPED on unpublish
        AssessmentResponse noAttempts = createAndPublish(
                admin.getId(), "Stop No Attempts", 30,
                baseTime.minusSeconds(60), baseTime.plusSeconds(3600));
        StopAssessmentResult stoppedNoAttempts = attemptService.stopAssessment(
                noAttempts.id(), admin.getId(), noAttempts.lockVersion());
        assertThatThrownBy(() -> assessmentService.unpublishAssessment(
                noAttempts.id(), new AssessmentActionRequest(stoppedNoAttempts.lockVersion())))
                .isInstanceOf(ConflictException.class)
                .extracting(ex -> ((ConflictException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ASSESSMENT_STOPPED);

        // 2. Stopped assessment WITH attempts -> 409 ASSESSMENT_STOPPED on unpublish
        AssessmentResponse withAttempts = createAndPublish(
                admin.getId(), "Stop With Attempts", 30,
                baseTime.minusSeconds(60), baseTime.plusSeconds(3600));
        invitationService.inviteCandidates(withAttempts.id(), List.of(cand.getEmail()), admin.getId());
        attemptService.startAttempt(cand.getId(), withAttempts.id());
        StopAssessmentResult stoppedWithAttempts = attemptService.stopAssessment(
                withAttempts.id(), admin.getId(), withAttempts.lockVersion());
        assertThatThrownBy(() -> assessmentService.unpublishAssessment(
                withAttempts.id(), new AssessmentActionRequest(stoppedWithAttempts.lockVersion())))
                .isInstanceOf(ConflictException.class)
                .extracting(ex -> ((ConflictException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ASSESSMENT_STOPPED);

        // 3. Unstopped assessment without attempts -> unpublish then republish succeeds
        AssessmentResponse unstopped = createAndPublish(
                admin.getId(), "Unstopped Republish", 30,
                baseTime.minusSeconds(60), baseTime.plusSeconds(3600));
        AssessmentResponse unpublished = assessmentService.unpublishAssessment(
                unstopped.id(), new AssessmentActionRequest(unstopped.lockVersion()));
        AssessmentResponse republished = assessmentService.publishAssessment(
                unpublished.id(), new AssessmentActionRequest(unpublished.lockVersion()));
        assertThat(republished.status().name()).isEqualTo("PUBLISHED");
    }

    @Test
    void stopFailureBetweenPhasesBlocksSavesAndExpiryAndRecoversViaJobAndAdminRetry() throws Exception {
        Instant baseTime = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        MutableClock clock = new MutableClock(baseTime);
        AttemptService normalService = newAttemptService(clock);

        User admin1 = createUser("stop-rec-admin1@example.com", Role.ADMIN);
        User admin2 = createUser("stop-rec-admin2@example.com", Role.ADMIN);
        User c1 = createUser("stop-rec-c1@example.com", Role.CANDIDATE);
        User c2 = createUser("stop-rec-c2@example.com", Role.CANDIDATE);
        User cLate = createUser("stop-rec-late@example.com", Role.CANDIDATE);

        // Create a failing snapshot repo for Phase 2 simulation
        AtomicBoolean failSnapshotLoad = new AtomicBoolean(true);
        AssessmentQuestionSnapshotRepository flakySnapshots = mock(AssessmentQuestionSnapshotRepository.class);
        doAnswer(inv -> {
            if (failSnapshotLoad.get()) {
                throw new IllegalStateException("Simulated Phase 2 failure");
            }
            return snapshotRepository.findWithOptionsByAssessmentIdOrderByQuestionOrderAsc(inv.getArgument(0));
        }).when(flakySnapshots).findWithOptionsByAssessmentIdOrderByQuestionOrderAsc(any());

        AttemptService failingPhase2Service = new AttemptService(
                userRepository,
                assessmentRepository,
                invitationRepository,
                stopMarkerRepository,
                flakySnapshots,
                attemptRepository,
                attemptAnswerRepository,
                scoringService,
                paperCacheService,
                objectMapper,
                clock,
                transactionManager);

        // Case A: Recovery via background job (safe on two instances)
        AssessmentResponse quizA = createAndPublish(
                admin1.getId(), "Recovery Job Quiz", 10,
                baseTime.minusSeconds(60), baseTime.plusSeconds(7200));
        invitationService.inviteCandidates(quizA.id(), List.of(c1.getEmail(), cLate.getEmail()), admin1.getId());
        AttemptSessionResponse sessA = normalService.startAttempt(c1.getId(), quizA.id());
        var qA = sessA.paper().questions().getFirst();
        String correctA = "{\"selectedOptionIds\":[\"" + qA.options().getFirst().optionSnapshotId() + "\"]}";
        normalService.saveAnswer(
                c1.getId(), sessA.attemptId(), qA.questionSnapshotId(),
                sessA.sessionId(), 1L, QuestionType.MCQ, objectMapper.readTree(correctA));

        Instant stopReqTime = baseTime.plusSeconds(100);
        clock.setInstant(stopReqTime);
        assertThatThrownBy(() -> failingPhase2Service.stopAssessment(quizA.id(), admin1.getId(), quizA.lockVersion()))
                .isInstanceOf(IllegalStateException.class);

        // Marker committed, stopped_at still null
        assertThat(stopMarkerRepository.existsById(quizA.id())).isTrue();
        assertThat(assessmentRepository.findById(quizA.id()).orElseThrow().getStoppedAt()).isNull();

        // Saves and starts stay rejected while stop is pending
        assertThatThrownBy(() -> normalService.saveAnswer(
                c1.getId(), sessA.attemptId(), qA.questionSnapshotId(),
                sessA.sessionId(), 2L, QuestionType.MCQ, objectMapper.readTree(correctA)))
                .isInstanceOf(ConflictException.class)
                .extracting(ex -> ((ConflictException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ASSESSMENT_STOPPED);
        assertThatThrownBy(() -> normalService.startAttempt(cLate.getId(), quizA.id()))
                .isInstanceOf(ConflictException.class)
                .extracting(ex -> ((ConflictException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ASSESSMENT_STOPPED);

        // Expiry job must NOT mark attempts EXPIRED while stop is pending
        clock.setInstant(sessA.deadlineAt().plusSeconds(30));
        AttemptExpiryJob expiryJob = new AttemptExpiryJob(attemptRepository, normalService, clock, 10);
        ExpiryBatchResult expRes = expiryJob.processNextBatch();
        assertThat(expRes.expiredCount()).isZero();
        assertThat(attemptRepository.findById(sessA.attemptId()).orElseThrow().getStatus())
                .isEqualTo(AttemptStatus.IN_PROGRESS);

        // Background recovery job runs concurrently on two instances -> only 1 completes using marker timestamp/actor
        AssessmentStopRecoveryJob rec1 = new AssessmentStopRecoveryJob(stopMarkerRepository, normalService, 10);
        AssessmentStopRecoveryJob rec2 = new AssessmentStopRecoveryJob(stopMarkerRepository, normalService, 10);
        CountDownLatch recGate = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<StopRecoveryResult> r1 = pool.submit(() -> {
                recGate.await();
                return rec1.processPendingStops();
            });
            Future<StopRecoveryResult> r2 = pool.submit(() -> {
                recGate.await();
                return rec2.processPendingStops();
            });
            recGate.countDown();
            StopRecoveryResult res1 = r1.get(10, TimeUnit.SECONDS);
            StopRecoveryResult res2 = r2.get(10, TimeUnit.SECONDS);
            assertThat(res1.completedCount() + res2.completedCount()).isEqualTo(1);
            assertThat(res1.failedCount() + res2.failedCount()).isZero();
        }

        var recoveredA = assessmentRepository.findById(quizA.id()).orElseThrow();
        assertThat(recoveredA.getStoppedAt()).isEqualTo(stopReqTime);
        assertThat(recoveredA.getStoppedBy()).isEqualTo(admin1.getId());
        Attempt stoppedAttemptA = attemptRepository.findById(sessA.attemptId()).orElseThrow();
        assertThat(stoppedAttemptA.getStatus()).isEqualTo(AttemptStatus.STOPPED);
        assertThat(stoppedAttemptA.getScore()).isEqualByComparingTo("2.00");

        // Case B: Admin retry after Phase 2 failure preserves original marker timestamp & actor
        clock.setInstant(baseTime);
        AssessmentResponse quizB = createAndPublish(
                admin1.getId(), "Recovery Retry Quiz", 10,
                baseTime.minusSeconds(60), baseTime.plusSeconds(7200));
        invitationService.inviteCandidates(quizB.id(), List.of(c2.getEmail()), admin1.getId());
        AttemptSessionResponse sessB = normalService.startAttempt(c2.getId(), quizB.id());

        Instant stopReqTimeB = baseTime.plusSeconds(200);
        clock.setInstant(stopReqTimeB);
        failSnapshotLoad.set(true);
        assertThatThrownBy(() -> failingPhase2Service.stopAssessment(quizB.id(), admin1.getId(), quizB.lockVersion()))
                .isInstanceOf(IllegalStateException.class);

        failSnapshotLoad.set(false);
        clock.setInstant(stopReqTimeB.plusSeconds(60));
        StopAssessmentResult retryResult = normalService.stopAssessment(
                quizB.id(), admin2.getId(), quizB.lockVersion());
        assertThat(retryResult.stoppedAt()).isEqualTo(stopReqTimeB);
        assertThat(retryResult.stoppedAttemptCount()).isEqualTo(1);
        var recoveredB = assessmentRepository.findById(quizB.id()).orElseThrow();
        assertThat(recoveredB.getStoppedAt()).isEqualTo(stopReqTimeB);
        assertThat(recoveredB.getStoppedBy()).isEqualTo(admin1.getId());
        assertThat(attemptRepository.findById(sessB.attemptId()).orElseThrow().getStatus())
                .isEqualTo(AttemptStatus.STOPPED);
    }

    @Test
    void concurrentStopAgainstSaveRepeated() throws Exception {
        Instant baseTime = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        MutableClock clock = new MutableClock(baseTime);
        AttemptService attemptService = newAttemptService(clock);
        User admin = createUser("conc-stop-save-admin@example.com", Role.ADMIN);

        int iterations = 10;
        int saveWon = 0;
        int stopWon = 0;
        for (int i = 0; i < iterations; i++) {
            User cand = createUser("conc-stop-save-c" + i + "@example.com", Role.CANDIDATE);
            AssessmentResponse quiz = createAndPublish(
                    admin.getId(), "Stop vs Save " + i, 30,
                    baseTime.minusSeconds(60), baseTime.plusSeconds(3600));
            invitationService.inviteCandidates(quiz.id(), List.of(cand.getEmail()), admin.getId());
            AttemptSessionResponse sess = attemptService.startAttempt(cand.getId(), quiz.id());
            var q1 = sess.paper().questions().getFirst();
            String correctPayload = "{\"selectedOptionIds\":[\"" + q1.options().getFirst().optionSnapshotId() + "\"]}";

            CountDownLatch gate = new CountDownLatch(1);
            AtomicReference<Throwable> saveErr = new AtomicReference<>();
            try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
                Future<StopAssessmentResult> stopF = pool.submit(() -> {
                    gate.await();
                    return attemptService.stopAssessment(quiz.id(), admin.getId(), quiz.lockVersion());
                });
                Future<SaveAnswerResult> saveF = pool.submit(() -> {
                    gate.await();
                    try {
                        return attemptService.saveAnswer(
                                cand.getId(), sess.attemptId(), q1.questionSnapshotId(),
                                sess.sessionId(), 1L, QuestionType.MCQ, objectMapper.readTree(correctPayload));
                    } catch (Throwable t) {
                        saveErr.set(t);
                        return null;
                    }
                });
                gate.countDown();
                stopF.get(10, TimeUnit.SECONDS);
                SaveAnswerResult saveRes = saveF.get(10, TimeUnit.SECONDS);

                Attempt attempt = attemptRepository.findById(sess.attemptId()).orElseThrow();
                assertThat(attempt.getStatus()).isEqualTo(AttemptStatus.STOPPED);
                if (saveRes != null) {
                    saveWon++;
                    assertThat(attempt.getScore()).isEqualByComparingTo("2.00");
                } else {
                    stopWon++;
                    assertThat(saveErr.get()).isInstanceOf(ConflictException.class);
                    assertThat(((ConflictException) saveErr.get()).getErrorCode())
                            .isEqualTo(ErrorCode.ASSESSMENT_STOPPED);
                    assertThat(attempt.getScore()).isEqualByComparingTo("0.00");
                }
            }
        }
        assertThat(saveWon + stopWon).isEqualTo(iterations);
    }

    @Test
    void concurrentStopAgainstStartRepeated() throws Exception {
        Instant baseTime = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        MutableClock clock = new MutableClock(baseTime);
        AttemptService attemptService = newAttemptService(clock);
        User admin = createUser("conc-stop-start-admin@example.com", Role.ADMIN);

        int iterations = 10;
        int startWon = 0;
        int stopWon = 0;
        for (int i = 0; i < iterations; i++) {
            User cand = createUser("conc-stop-start-c" + i + "@example.com", Role.CANDIDATE);
            AssessmentResponse quiz = createAndPublish(
                    admin.getId(), "Stop vs Start " + i, 30,
                    baseTime.minusSeconds(60), baseTime.plusSeconds(3600));
            invitationService.inviteCandidates(quiz.id(), List.of(cand.getEmail()), admin.getId());

            CountDownLatch gate = new CountDownLatch(1);
            AtomicReference<Throwable> startErr = new AtomicReference<>();
            try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
                Future<StopAssessmentResult> stopF = pool.submit(() -> {
                    gate.await();
                    return attemptService.stopAssessment(quiz.id(), admin.getId(), quiz.lockVersion());
                });
                Future<AttemptSessionResponse> startF = pool.submit(() -> {
                    gate.await();
                    try {
                        return attemptService.startAttempt(cand.getId(), quiz.id());
                    } catch (Throwable t) {
                        startErr.set(t);
                        return null;
                    }
                });
                gate.countDown();
                stopF.get(10, TimeUnit.SECONDS);
                AttemptSessionResponse startRes = startF.get(10, TimeUnit.SECONDS);
                if (startRes != null) {
                    startWon++;
                    Attempt attempt = attemptRepository.findById(startRes.attemptId()).orElseThrow();
                    assertThat(attempt.getStatus()).isEqualTo(AttemptStatus.STOPPED);
                } else {
                    stopWon++;
                    assertThat(startErr.get()).isInstanceOf(ConflictException.class);
                    assertThat(((ConflictException) startErr.get()).getErrorCode())
                            .isEqualTo(ErrorCode.ASSESSMENT_STOPPED);
                }
            }
        }
        assertThat(startWon + stopWon).isEqualTo(iterations);
    }

    @Test
    void concurrentStopAgainstSubmitRepeated() throws Exception {
        Instant baseTime = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        MutableClock clock = new MutableClock(baseTime);
        AttemptService attemptService = newAttemptService(clock);
        User admin = createUser("conc-stop-submit-admin@example.com", Role.ADMIN);

        int iterations = 10;
        int submitWon = 0;
        int stopWon = 0;
        for (int i = 0; i < iterations; i++) {
            User cand = createUser("conc-stop-submit-c" + i + "@example.com", Role.CANDIDATE);
            AssessmentResponse quiz = createAndPublish(
                    admin.getId(), "Stop vs Submit " + i, 30,
                    baseTime.minusSeconds(60), baseTime.plusSeconds(3600));
            invitationService.inviteCandidates(quiz.id(), List.of(cand.getEmail()), admin.getId());
            AttemptSessionResponse sess = attemptService.startAttempt(cand.getId(), quiz.id());
            var q1 = sess.paper().questions().getFirst();
            attemptService.saveAnswer(
                    cand.getId(), sess.attemptId(), q1.questionSnapshotId(),
                    sess.sessionId(), 1L, QuestionType.MCQ,
                    objectMapper.readTree("{\"selectedOptionIds\":[\"" + q1.options().getFirst().optionSnapshotId() + "\"]}"));

            CountDownLatch gate = new CountDownLatch(1);
            AtomicReference<Throwable> submitErr = new AtomicReference<>();
            try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
                Future<StopAssessmentResult> stopF = pool.submit(() -> {
                    gate.await();
                    return attemptService.stopAssessment(quiz.id(), admin.getId(), quiz.lockVersion());
                });
                Future<AttemptSubmitResponse> submitF = pool.submit(() -> {
                    gate.await();
                    try {
                        return attemptService.submitAttempt(cand.getId(), sess.attemptId(), sess.sessionId());
                    } catch (Throwable t) {
                        submitErr.set(t);
                        return null;
                    }
                });
                gate.countDown();
                stopF.get(10, TimeUnit.SECONDS);
                AttemptSubmitResponse submitRes = submitF.get(10, TimeUnit.SECONDS);

                Attempt attempt = attemptRepository.findById(sess.attemptId()).orElseThrow();
                assertThat(attempt.getScore()).isEqualByComparingTo("2.00");
                if (submitRes != null) {
                    submitWon++;
                    assertThat(attempt.getStatus()).isEqualTo(AttemptStatus.SUBMITTED);
                } else {
                    stopWon++;
                    assertThat(submitErr.get()).isInstanceOf(ConflictException.class);
                    assertThat(((ConflictException) submitErr.get()).getErrorCode())
                            .isEqualTo(ErrorCode.ASSESSMENT_STOPPED);
                    assertThat(attempt.getStatus()).isEqualTo(AttemptStatus.STOPPED);
                }
            }
        }
        assertThat(submitWon + stopWon).isEqualTo(iterations);
    }

    @Test
    void concurrentExpiryAgainstSubmitRepeated() throws Exception {
        Instant baseTime = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        MutableClock clock = new MutableClock(baseTime);
        AttemptService attemptService = newAttemptService(clock);
        User admin = createUser("conc-exp-sub-admin@example.com", Role.ADMIN);

        AssessmentResponse quiz = createAndPublish(
                admin.getId(), "Expiry vs Submit Quiz", 10,
                baseTime.minusSeconds(60), baseTime.plusSeconds(7200));

        int iterations = 10;
        for (int i = 0; i < iterations; i++) {
            clock.setInstant(baseTime);
            User cand = createUser("conc-exp-sub-c" + i + "@example.com", Role.CANDIDATE);
            invitationService.inviteCandidates(quiz.id(), List.of(cand.getEmail()), admin.getId());
            AttemptSessionResponse sess = attemptService.startAttempt(cand.getId(), quiz.id());
            var q1 = sess.paper().questions().getFirst();
            attemptService.saveAnswer(
                    cand.getId(), sess.attemptId(), q1.questionSnapshotId(),
                    sess.sessionId(), 1L, QuestionType.MCQ,
                    objectMapper.readTree("{\"selectedOptionIds\":[\"" + q1.options().getFirst().optionSnapshotId() + "\"]}"));

            clock.setInstant(sess.deadlineAt().plusSeconds(10));
            AttemptExpiryJob expiryJob = new AttemptExpiryJob(attemptRepository, attemptService, clock, 10);

            CountDownLatch gate = new CountDownLatch(1);
            AtomicReference<Throwable> submitErr = new AtomicReference<>();
            try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
                Future<ExpiryBatchResult> jobF = pool.submit(() -> {
                    gate.await();
                    return expiryJob.processNextBatch();
                });
                Future<AttemptSubmitResponse> subF = pool.submit(() -> {
                    gate.await();
                    try {
                        return attemptService.submitAttempt(cand.getId(), sess.attemptId(), sess.sessionId());
                    } catch (Throwable t) {
                        submitErr.set(t);
                        return null;
                    }
                });
                gate.countDown();
                jobF.get(10, TimeUnit.SECONDS);
                assertThat(subF.get(10, TimeUnit.SECONDS)).isNull();
                assertThat(submitErr.get()).isInstanceOf(ConflictException.class);
                assertThat(((ConflictException) submitErr.get()).getErrorCode())
                        .isEqualTo(ErrorCode.ATTEMPT_EXPIRED);
            }
            Attempt expired = attemptRepository.findById(sess.attemptId()).orElseThrow();
            assertThat(expired.getStatus()).isEqualTo(AttemptStatus.EXPIRED);
            assertThat(expired.getScore()).isEqualByComparingTo("2.00");
        }
    }

    @Test
    void concurrentRemoveAgainstSaveRepeated() throws Exception {
        Instant baseTime = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        MutableClock clock = new MutableClock(baseTime);
        AttemptService attemptService = newAttemptService(clock);
        User admin = createUser("conc-rem-save-admin@example.com", Role.ADMIN);

        AssessmentResponse quiz = createAndPublish(
                admin.getId(), "Remove vs Save Quiz", 30,
                baseTime.minusSeconds(60), baseTime.plusSeconds(7200));

        int iterations = 10;
        int saveWon = 0;
        int removeWon = 0;
        for (int i = 0; i < iterations; i++) {
            User cand = createUser("conc-rem-save-c" + i + "@example.com", Role.CANDIDATE);
            invitationService.inviteCandidates(quiz.id(), List.of(cand.getEmail()), admin.getId());
            AttemptSessionResponse sess = attemptService.startAttempt(cand.getId(), quiz.id());
            var q1 = sess.paper().questions().getFirst();
            String payload = "{\"selectedOptionIds\":[\"" + q1.options().getFirst().optionSnapshotId() + "\"]}";

            CountDownLatch gate = new CountDownLatch(1);
            AtomicReference<Throwable> saveErr = new AtomicReference<>();
            try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
                Future<AdminAttemptActionResult> remF = pool.submit(() -> {
                    gate.await();
                    return attemptService.removeCandidate(
                            quiz.id(), sess.attemptId(), admin.getId(), "Proctor removal");
                });
                Future<SaveAnswerResult> saveF = pool.submit(() -> {
                    gate.await();
                    try {
                        return attemptService.saveAnswer(
                                cand.getId(), sess.attemptId(), q1.questionSnapshotId(),
                                sess.sessionId(), 1L, QuestionType.MCQ, objectMapper.readTree(payload));
                    } catch (Throwable t) {
                        saveErr.set(t);
                        return null;
                    }
                });
                gate.countDown();
                AdminAttemptActionResult remRes = remF.get(10, TimeUnit.SECONDS);
                SaveAnswerResult saveRes = saveF.get(10, TimeUnit.SECONDS);

                assertThat(remRes.status()).isEqualTo(AttemptStatus.TERMINATED);
                Attempt terminated = attemptRepository.findById(sess.attemptId()).orElseThrow();
                assertThat(terminated.getStatus()).isEqualTo(AttemptStatus.TERMINATED);
                if (saveRes != null) {
                    saveWon++;
                    assertThat(attemptAnswerRepository.findByAttemptId(sess.attemptId())).hasSize(1);
                    assertThat(terminated.getScore()).isEqualByComparingTo("2.00");
                } else {
                    removeWon++;
                    assertThat(saveErr.get()).isInstanceOf(ConflictException.class);
                    assertThat(((ConflictException) saveErr.get()).getErrorCode())
                            .isEqualTo(ErrorCode.ATTEMPT_TERMINATED);
                    assertThat(terminated.getScore()).isEqualByComparingTo("0.00");
                }
            }
        }
        assertThat(saveWon + removeWon).isEqualTo(iterations);
    }

    @Test
    void concurrentStopAgainstUnpublishRepeatedNeverLeavesMarkerOnDraftOrBlocksRepublish() throws Exception {
        Instant baseTime = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        MutableClock clock = new MutableClock(baseTime);
        AttemptService attemptService = newAttemptService(clock);
        User admin = createUser("conc-stop-unpub-admin@example.com", Role.ADMIN);
        User cand = createUser("conc-stop-unpub-cand@example.com", Role.CANDIDATE);

        int iterations = 10;
        for (int i = 0; i < iterations; i++) {
            AssessmentResponse quiz = createAndPublish(
                    admin.getId(), "Stop vs Unpublish " + i, 30,
                    baseTime.minusSeconds(60), baseTime.plusSeconds(3600));

            CountDownLatch gate = new CountDownLatch(1);
            AtomicReference<Throwable> stopErr = new AtomicReference<>();
            AtomicReference<Throwable> unpubErr = new AtomicReference<>();

            try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
                Future<StopAssessmentResult> stopF = pool.submit(() -> {
                    gate.await();
                    try {
                        return attemptService.stopAssessment(quiz.id(), admin.getId(), quiz.lockVersion());
                    } catch (Throwable t) {
                        stopErr.set(t);
                        return null;
                    }
                });
                Future<AssessmentResponse> unpubF = pool.submit(() -> {
                    gate.await();
                    try {
                        return assessmentService.unpublishAssessment(
                                quiz.id(), new AssessmentActionRequest(quiz.lockVersion()));
                    } catch (Throwable t) {
                        unpubErr.set(t);
                        return null;
                    }
                });
                gate.countDown();
                StopAssessmentResult stopRes = stopF.get(10, TimeUnit.SECONDS);
                AssessmentResponse unpubRes = unpubF.get(10, TimeUnit.SECONDS);

                // Exactly one of stop or unpublish wins
                assertThat((stopRes != null) ^ (unpubRes != null)).isTrue();
                var current = assessmentRepository.findById(quiz.id()).orElseThrow();
                if (unpubRes != null) {
                    assertThat(current.getStatus().name()).isEqualTo("DRAFT");
                    assertThat(current.getStoppedAt()).isNull();
                    assertThat(stopMarkerRepository.existsById(quiz.id())).isFalse();
                    assertThat(stopErr.get()).isInstanceOf(ConflictException.class);

                    // Republishing must succeed and allow candidate start/save
                    AssessmentResponse republished = assessmentService.publishAssessment(
                            quiz.id(), new AssessmentActionRequest(current.getLockVersion()));
                    invitationService.inviteCandidates(republished.id(), List.of(cand.getEmail()), admin.getId());
                    AttemptSessionResponse started = attemptService.startAttempt(cand.getId(), republished.id());
                    assertThat(started.attemptId()).isNotNull();
                } else {
                    assertThat(current.getStatus().name()).isEqualTo("PUBLISHED");
                    assertThat(current.getStoppedAt()).isNotNull();
                    assertThat(unpubErr.get()).isInstanceOf(ConflictException.class);
                }
            }
        }
    }

    @Test
    void concurrentStopAgainstArchiveRepeatedNeverLeavesMarkerOnArchivedAssessment() throws Exception {
        Instant baseTime = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        MutableClock clock = new MutableClock(baseTime);
        AttemptService attemptService = newAttemptService(clock);
        User admin = createUser("conc-stop-arch-admin@example.com", Role.ADMIN);

        int iterations = 10;
        for (int i = 0; i < iterations; i++) {
            AssessmentResponse quiz = createAndPublish(
                    admin.getId(), "Stop vs Archive " + i, 30,
                    baseTime.minusSeconds(60), baseTime.plusSeconds(3600));

            CountDownLatch gate = new CountDownLatch(1);
            AtomicReference<Throwable> stopErr = new AtomicReference<>();
            AtomicReference<Throwable> archErr = new AtomicReference<>();

            try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
                Future<StopAssessmentResult> stopF = pool.submit(() -> {
                    gate.await();
                    try {
                        return attemptService.stopAssessment(quiz.id(), admin.getId(), quiz.lockVersion());
                    } catch (Throwable t) {
                        stopErr.set(t);
                        return null;
                    }
                });
                Future<AssessmentResponse> archF = pool.submit(() -> {
                    gate.await();
                    try {
                        return assessmentService.archiveAssessment(
                                quiz.id(), new AssessmentActionRequest(quiz.lockVersion()));
                    } catch (Throwable t) {
                        archErr.set(t);
                        return null;
                    }
                });
                gate.countDown();
                StopAssessmentResult stopRes = stopF.get(10, TimeUnit.SECONDS);
                AssessmentResponse archRes = archF.get(10, TimeUnit.SECONDS);

                assertThat((stopRes != null) ^ (archRes != null)).isTrue();
                var current = assessmentRepository.findById(quiz.id()).orElseThrow();
                if (archRes != null) {
                    assertThat(current.getStatus().name()).isEqualTo("ARCHIVED");
                    assertThat(current.getStoppedAt()).isNull();
                    assertThat(stopMarkerRepository.existsById(quiz.id())).isFalse();
                    assertThat(stopErr.get()).isInstanceOf(ConflictException.class);
                } else {
                    assertThat(current.getStatus().name()).isEqualTo("PUBLISHED");
                    assertThat(current.getStoppedAt()).isNotNull();
                    assertThat(archErr.get()).isInstanceOf(ConflictException.class);
                }
            }
        }
    }

    private User createUser(String email, Role role) {
        User user = new User();
        user.setEmail(email);
        user.setFullName("Test User");
        user.setPasswordHash("hashed");
        user.setRole(role);
        user.setEmailVerified(true);
        user.setEnabled(true);
        return userRepository.saveAndFlush(user);
    }

    private AssessmentResponse createAndPublish(
            UUID adminId, String title, int durationMinutes, Instant startsAt, Instant endsAt) {
        Topic topic = new Topic();
        topic.setName(title + " Topic");
        topic.setSlug(UUID.randomUUID().toString());
        UUID topicId = topicRepository.saveAndFlush(topic).getId();

        Mcq mcq = new Mcq();
        mcq.setTopicId(topicId);
        mcq.setPromptMarkdown("Pick true");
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
        UUID mcqId = mcqRepository.saveAndFlush(mcq).getId();

        AssessmentResponse draft = assessmentService.createAssessment(
                new CreateAssessmentRequest(title, "Desc", "Rules", durationMinutes, startsAt, endsAt),
                adminId);
        AssessmentResponse withQ = assessmentService.replaceQuestions(
                draft.id(),
                new ReplaceAssessmentQuestionsRequest(
                        draft.lockVersion(),
                        List.of(new AssessmentQuestionItemRequest(
                                mcqId, new BigDecimal("2.00"), new BigDecimal("0.50")))));
        return assessmentService.publishAssessment(
                withQ.id(), new AssessmentActionRequest(withQ.lockVersion()));
    }

    private static final class MutableClock extends Clock {
        private final AtomicReference<Instant> current;

        MutableClock(Instant initial) {
            this.current = new AtomicReference<>(initial);
        }

        void setInstant(Instant next) {
            current.set(next);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current.get();
        }
    }
}

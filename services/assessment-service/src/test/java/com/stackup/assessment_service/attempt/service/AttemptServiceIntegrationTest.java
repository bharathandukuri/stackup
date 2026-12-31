package com.stackup.assessment_service.attempt.service;

import com.stackup.assessment_service.assessment.dto.AssessmentActionRequest;
import com.stackup.assessment_service.assessment.dto.AssessmentQuestionItemRequest;
import com.stackup.assessment_service.assessment.dto.AssessmentResponse;
import com.stackup.assessment_service.assessment.dto.CreateAssessmentRequest;
import com.stackup.assessment_service.assessment.dto.ReplaceAssessmentQuestionsRequest;
import com.stackup.assessment_service.assessment.repository.AssessmentQuestionSnapshotRepository;
import com.stackup.assessment_service.assessment.repository.AssessmentRepository;
import com.stackup.assessment_service.assessment.service.AssessmentService;
import com.stackup.assessment_service.attempt.dto.AttemptSessionResponse;
import com.stackup.assessment_service.attempt.dto.AttemptSubmitResponse;
import com.stackup.assessment_service.attempt.dto.SaveAnswerResult;
import com.stackup.assessment_service.attempt.model.Attempt;
import com.stackup.assessment_service.attempt.model.AttemptStatus;
import com.stackup.assessment_service.attempt.model.QuestionType;
import com.stackup.assessment_service.attempt.repository.AssessmentInvitationRepository;
import com.stackup.assessment_service.attempt.repository.AssessmentStopMarkerRepository;
import com.stackup.assessment_service.attempt.repository.AttemptAnswerRepository;
import com.stackup.assessment_service.attempt.repository.AttemptRepository;
import com.stackup.assessment_service.auth.exception.EmailNotVerifiedException;
import com.stackup.assessment_service.common.exception.ConflictException;
import com.stackup.assessment_service.common.exception.ErrorCode;
import com.stackup.assessment_service.common.exception.ResourceNotFoundException;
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
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AttemptServiceIntegrationTest extends AbstractIntegrationTest {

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
    void startEnforcesAllAccessAndWindowGuardsAndCapsDeadlineAtEndsAt() {
        Instant baseTime = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        MutableClock clock = new MutableClock(baseTime);
        AttemptService attemptService = newAttemptService(clock);

        User admin = createUser("eng-admin@example.com", Role.ADMIN, true);
        User disabled = createUser("eng-disabled@example.com", Role.CANDIDATE, true);
        disabled.setEnabled(false);
        userRepository.saveAndFlush(disabled);
        User unverified = createUser("eng-unverified@example.com", Role.CANDIDATE, false);
        User uninvited = createUser("eng-uninvited@example.com", Role.CANDIDATE, true);
        User revoked = createUser("eng-revoked@example.com", Role.CANDIDATE, true);
        User candidate = createUser("eng-cand@example.com", Role.CANDIDATE, true);

        // Published assessment with 60 min window and 60 min duration; starting 40 min in caps deadlineAt at endsAt
        Instant startsAt = baseTime.plusSeconds(600); // upcoming initially
        Instant endsAt = startsAt.plusSeconds(3600);
        AssessmentResponse published = createAndPublish(
                admin.getId(), "Window Guard Quiz", 60, startsAt, endsAt);
        invitationService.inviteCandidates(
                published.id(), List.of(candidate.getEmail(), revoked.getEmail()), admin.getId());
        var revokedInv = invitationRepository
                .findByAssessmentIdAndLowerEmailIn(published.id(), List.of(revoked.getEmail()))
                .getFirst();
        invitationService.revokeInvitation(published.id(), revokedInv.getId(), admin.getId());

        // Non-admin / enabled / verified / invited / revoked checks
        assertThatThrownBy(() -> attemptService.startAttempt(admin.getId(), published.id()))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> attemptService.startAttempt(disabled.getId(), published.id()))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> attemptService.startAttempt(unverified.getId(), published.id()))
                .isInstanceOf(EmailNotVerifiedException.class);
        assertThatThrownBy(() -> attemptService.startAttempt(uninvited.getId(), published.id()))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> attemptService.startAttempt(revoked.getId(), published.id()))
                .isInstanceOf(AccessDeniedException.class);

        // Upcoming -> ASSESSMENT_NOT_LIVE
        assertThatThrownBy(() -> attemptService.startAttempt(candidate.getId(), published.id()))
                .isInstanceOf(ConflictException.class)
                .extracting(ex -> ((ConflictException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ASSESSMENT_NOT_LIVE);

        // Ended -> ASSESSMENT_NOT_LIVE
        clock.setInstant(endsAt);
        assertThatThrownBy(() -> attemptService.startAttempt(candidate.getId(), published.id()))
                .isInstanceOf(ConflictException.class)
                .extracting(ex -> ((ConflictException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ASSESSMENT_NOT_LIVE);

        // Draft -> ResourceNotFoundException
        AssessmentResponse draft = assessmentService.createAssessment(
                new CreateAssessmentRequest("Draft Quiz", null, null, 30, null, null),
                admin.getId());
        assertThatThrownBy(() -> attemptService.startAttempt(candidate.getId(), draft.id()))
                .isInstanceOf(ResourceNotFoundException.class);

        // Move clock inside live window (ends in 20 min < 60 min duration) -> deadlineAt capped at endsAt
        clock.setInstant(endsAt.minusSeconds(1200));
        AttemptSessionResponse session = attemptService.startAttempt(candidate.getId(), published.id());
        assertThat(session.deadlineAt()).isEqualTo(endsAt);
        assertThat(session.sessionEpoch()).isEqualTo(1L);

        // Existing attempt past grace on startAttempt -> finalizes as EXPIRED and rejects with ATTEMPT_EXPIRED
        User expiredStartCand = createUser("eng-exp-start@example.com", Role.CANDIDATE, true);
        invitationService.inviteCandidates(published.id(), List.of(expiredStartCand.getEmail()), admin.getId());
        AttemptSessionResponse expSession = attemptService.startAttempt(expiredStartCand.getId(), published.id());
        clock.setInstant(expSession.deadlineAt().plusSeconds(6));
        // Keep assessment window open by testing on a second published assessment with long endsAt
        AssessmentResponse longPublished = createAndPublish(
                admin.getId(), "Long Window Quiz", 10, baseTime, baseTime.plusSeconds(7200));
        invitationService.inviteCandidates(
                longPublished.id(),
                List.of(expiredStartCand.getEmail(), candidate.getEmail()),
                admin.getId());
        clock.setInstant(baseTime.plusSeconds(60));
        AttemptSessionResponse longExpSession = attemptService.startAttempt(expiredStartCand.getId(), longPublished.id());
        clock.setInstant(longExpSession.deadlineAt().plusSeconds(6));
        assertThatThrownBy(() -> attemptService.startAttempt(expiredStartCand.getId(), longPublished.id()))
                .isInstanceOf(ConflictException.class)
                .extracting(ex -> ((ConflictException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ATTEMPT_EXPIRED);
        assertThat(attemptRepository.findById(longExpSession.attemptId()).orElseThrow().getStatus())
                .isEqualTo(AttemptStatus.EXPIRED);
        // Subsequent start on already-EXPIRED attempt -> ATTEMPT_EXPIRED
        assertThatThrownBy(() -> attemptService.startAttempt(expiredStartCand.getId(), longPublished.id()))
                .isInstanceOf(ConflictException.class)
                .extracting(ex -> ((ConflictException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ATTEMPT_EXPIRED);

        // Existing SUBMITTED attempt -> ATTEMPT_ALREADY_FINALIZED
        AttemptSessionResponse subSession = attemptService.startAttempt(candidate.getId(), longPublished.id());
        attemptService.submitAttempt(candidate.getId(), subSession.attemptId(), subSession.sessionId());
        assertThatThrownBy(() -> attemptService.startAttempt(candidate.getId(), longPublished.id()))
                .isInstanceOf(ConflictException.class)
                .extracting(ex -> ((ConflictException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ATTEMPT_ALREADY_FINALIZED);

        // Existing TERMINATED attempt -> ATTEMPT_TERMINATED
        User termCand = createUser("eng-term@example.com", Role.CANDIDATE, true);
        invitationService.inviteCandidates(longPublished.id(), List.of(termCand.getEmail()), admin.getId());
        AttemptSessionResponse termSession = attemptService.startAttempt(termCand.getId(), longPublished.id());
        jdbcTemplate.update(
                "UPDATE attempts SET status = 'TERMINATED', active_session_id = NULL, finalized_at = NOW(), terminated_at = NOW(), termination_reason = 'test' WHERE id = ?",
                termSession.attemptId());
        assertThatThrownBy(() -> attemptService.startAttempt(termCand.getId(), longPublished.id()))
                .isInstanceOf(ConflictException.class)
                .extracting(ex -> ((ConflictException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ATTEMPT_TERMINATED);

        // Stopped assessment -> ASSESSMENT_STOPPED
        jdbcTemplate.update("UPDATE assessments SET stopped_at = NOW() WHERE id = ?", published.id());
        assertThatThrownBy(() -> attemptService.startAttempt(candidate.getId(), published.id()))
                .isInstanceOf(ConflictException.class)
                .extracting(ex -> ((ConflictException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ASSESSMENT_STOPPED);
    }

    @Test
    void resumeRotatesSessionSaveHandlesClearRetryStaleAndGraceAndLateSaveOrResumeExpiresAttempt() {
        Instant baseTime = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        MutableClock clock = new MutableClock(baseTime);
        AttemptService attemptService = newAttemptService(clock);

        User admin = createUser("flow-admin@example.com", Role.ADMIN, true);
        User candidate = createUser("flow-cand@example.com", Role.CANDIDATE, true);

        AssessmentResponse published = createAndPublish(
                admin.getId(), "Lifecycle Quiz", 30,
                baseTime.minusSeconds(60), baseTime.plusSeconds(7200));
        invitationService.inviteCandidates(published.id(), List.of(candidate.getEmail()), admin.getId());

        AttemptSessionResponse session1 = attemptService.startAttempt(candidate.getId(), published.id());
        var q1 = session1.paper().questions().getFirst();
        UUID correctOptId = q1.options().getFirst().optionSnapshotId();
        UUID wrongOptId = q1.options().get(1).optionSnapshotId();

        // Save answer in session 1
        String selectCorrect = "{\"selectedOptionIds\":[\"" + correctOptId + "\"]}";
        SaveAnswerResult saved1 = attemptService.saveAnswer(
                candidate.getId(), session1.attemptId(), q1.questionSnapshotId(),
                session1.sessionId(), 1L, QuestionType.MCQ, objectMapper.readTree(selectCorrect));
        assertThat(saved1.sessionEpoch()).isEqualTo(1L);

        // Exact retry returns 200 idempotently
        SaveAnswerResult retry1 = attemptService.saveAnswer(
                candidate.getId(), session1.attemptId(), q1.questionSnapshotId(),
                session1.sessionId(), 1L, QuestionType.MCQ, objectMapper.readTree(selectCorrect));
        assertThat(retry1.clientSeq()).isEqualTo(1L);

        // Stale sequence (seq=0) or mismatched payload at seq=1 throws ATTEMPT_STALE_WRITE
        String selectWrong = "{\"selectedOptionIds\":[\"" + wrongOptId + "\"]}";
        assertThatThrownBy(() -> attemptService.saveAnswer(
                candidate.getId(), session1.attemptId(), q1.questionSnapshotId(),
                session1.sessionId(), 1L, QuestionType.MCQ, objectMapper.readTree(selectWrong)))
                .isInstanceOf(ConflictException.class)
                .extracting(ex -> ((ConflictException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ATTEMPT_STALE_WRITE);

        // Resume rotates sessionId and increments epoch; old session1 gets ATTEMPT_SESSION_TAKEN_OVER
        AttemptSessionResponse session2 = attemptService.resumeAttempt(candidate.getId(), session1.attemptId());
        assertThat(session2.sessionId()).isNotEqualTo(session1.sessionId());
        assertThat(session2.sessionEpoch()).isEqualTo(2L);
        assertThat(session2.answers()).hasSize(1);

        assertThatThrownBy(() -> attemptService.saveAnswer(
                candidate.getId(), session1.attemptId(), q1.questionSnapshotId(),
                session1.sessionId(), 2L, QuestionType.MCQ, objectMapper.readTree(selectWrong)))
                .isInstanceOf(ConflictException.class)
                .extracting(ex -> ((ConflictException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ATTEMPT_SESSION_TAKEN_OVER);

        // Clear answer within 5s grace period (deadlineAt + 4s) succeeds!
        clock.setInstant(session2.deadlineAt().plusSeconds(4));
        attemptService.saveAnswer(
                candidate.getId(), session2.attemptId(), q1.questionSnapshotId(),
                session2.sessionId(), 1L, QuestionType.MCQ,
                objectMapper.readTree("{\"selectedOptionIds\":[]}"));

        // Save after deadline + 5s grace (deadlineAt + 6s) rejects with ATTEMPT_EXPIRED AND persists EXPIRED
        clock.setInstant(session2.deadlineAt().plusSeconds(6));
        assertThatThrownBy(() -> attemptService.saveAnswer(
                candidate.getId(), session2.attemptId(), q1.questionSnapshotId(),
                session2.sessionId(), 2L, QuestionType.MCQ, objectMapper.readTree(selectCorrect)))
                .isInstanceOf(ConflictException.class)
                .extracting(ex -> ((ConflictException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ATTEMPT_EXPIRED);

        Attempt expired = attemptRepository.findById(session2.attemptId()).orElseThrow();
        assertThat(expired.getStatus()).isEqualTo(AttemptStatus.EXPIRED);
        assertThat(expired.getActiveSessionId()).isNull();
        assertThat(expired.getFinalizedAt()).isNotNull();
        // Cleared answer before expiry scored 0.00
        assertThat(expired.getScore()).isEqualByComparingTo("0.00");

        // Resume on another expired IN_PROGRESS attempt also finalizes & keeps EXPIRED
        User cand2 = createUser("flow-cand2@example.com", Role.CANDIDATE, true);
        invitationService.inviteCandidates(published.id(), List.of(cand2.getEmail()), admin.getId());
        clock.setInstant(baseTime);
        AttemptSessionResponse cand2Session = attemptService.startAttempt(cand2.getId(), published.id());
        clock.setInstant(cand2Session.deadlineAt().plusSeconds(10));

        assertThatThrownBy(() -> attemptService.resumeAttempt(cand2.getId(), cand2Session.attemptId()))
                .isInstanceOf(ConflictException.class)
                .extracting(ex -> ((ConflictException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ATTEMPT_EXPIRED);
        assertThat(attemptRepository.findById(cand2Session.attemptId()).orElseThrow().getStatus())
                .isEqualTo(AttemptStatus.EXPIRED);
    }

    @Test
    void concurrentDoubleStartCreatesOneAttemptAndDoubleSubmitScoresOnce() throws Exception {
        Instant baseTime = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        MutableClock clock = new MutableClock(baseTime);
        AttemptService attemptService = newAttemptService(clock);

        User admin = createUser("conc-start-admin@example.com", Role.ADMIN, true);
        User candidate = createUser("conc-start-cand@example.com", Role.CANDIDATE, true);

        AssessmentResponse published = createAndPublish(
                admin.getId(), "Concurrent Start & Submit", 30,
                baseTime.minusSeconds(60), baseTime.plusSeconds(3600));
        invitationService.inviteCandidates(published.id(), List.of(candidate.getEmail()), admin.getId());

        // 1. Concurrent double start
        CountDownLatch startGate = new CountDownLatch(1);
        AttemptSessionResponse s1;
        AttemptSessionResponse s2;
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<AttemptSessionResponse> f1 = pool.submit(() -> {
                startGate.await();
                return attemptService.startAttempt(candidate.getId(), published.id());
            });
            Future<AttemptSessionResponse> f2 = pool.submit(() -> {
                startGate.await();
                return attemptService.startAttempt(candidate.getId(), published.id());
            });
            startGate.countDown();
            s1 = f1.get();
            s2 = f2.get();
        }

        assertThat(s1.attemptId()).isEqualTo(s2.attemptId());
        assertThat(attemptRepository.findAll()).hasSize(1);

        // Identify currently winning session from DB
        Attempt activeAttempt = attemptRepository.findById(s1.attemptId()).orElseThrow();
        UUID winningSessionId = activeAttempt.getActiveSessionId();
        var q1 = s1.paper().questions().getFirst();
        UUID correctOptId = q1.options().getFirst().optionSnapshotId();

        attemptService.saveAnswer(
                candidate.getId(), activeAttempt.getId(), q1.questionSnapshotId(),
                winningSessionId, 1L, QuestionType.MCQ,
                objectMapper.readTree("{\"selectedOptionIds\":[\"" + correctOptId + "\"]}"));

        // 2. Concurrent double submit -> both succeed idempotently, scored once
        CountDownLatch submitGate = new CountDownLatch(1);
        AttemptSubmitResponse sub1;
        AttemptSubmitResponse sub2;
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<AttemptSubmitResponse> f1 = pool.submit(() -> {
                submitGate.await();
                return attemptService.submitAttempt(candidate.getId(), activeAttempt.getId(), winningSessionId);
            });
            Future<AttemptSubmitResponse> f2 = pool.submit(() -> {
                submitGate.await();
                return attemptService.submitAttempt(candidate.getId(), activeAttempt.getId(), winningSessionId);
            });
            submitGate.countDown();
            sub1 = f1.get();
            sub2 = f2.get();
        }

        assertThat(sub1.status()).isEqualTo(AttemptStatus.SUBMITTED);
        assertThat(sub2.status()).isEqualTo(AttemptStatus.SUBMITTED);
        assertThat(sub1.submittedAt()).isEqualTo(sub2.submittedAt());

        Attempt submitted = attemptRepository.findById(activeAttempt.getId()).orElseThrow();
        assertThat(submitted.getScore()).isEqualByComparingTo("2.00");
        assertThat(submitted.getMaxScore()).isEqualByComparingTo("2.00");
    }

    @Test
    void concurrentSaveAgainstSubmitAndSaveAgainstTakeoverMaintainStrictConsistency() throws Exception {
        Instant baseTime = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        MutableClock clock = new MutableClock(baseTime);
        AttemptService attemptService = newAttemptService(clock);

        User admin = createUser("conc-race-admin@example.com", Role.ADMIN, true);
        User cand1 = createUser("conc-race-c1@example.com", Role.CANDIDATE, true);
        User cand2 = createUser("conc-race-c2@example.com", Role.CANDIDATE, true);

        AssessmentResponse published = createAndPublish(
                admin.getId(), "Concurrent Save Races", 30,
                baseTime.minusSeconds(60), baseTime.plusSeconds(3600));
        invitationService.inviteCandidates(
                published.id(), List.of(cand1.getEmail(), cand2.getEmail()), admin.getId());

        // Race A: save vs submit for cand1
        AttemptSessionResponse c1Session = attemptService.startAttempt(cand1.getId(), published.id());
        var q1 = c1Session.paper().questions().getFirst();
        UUID correctOptId = q1.options().getFirst().optionSnapshotId();

        CountDownLatch gateA = new CountDownLatch(1);
        AtomicReference<Throwable> saveErr = new AtomicReference<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<SaveAnswerResult> saveFuture = pool.submit(() -> {
                gateA.await();
                try {
                    return attemptService.saveAnswer(
                            cand1.getId(), c1Session.attemptId(), q1.questionSnapshotId(),
                            c1Session.sessionId(), 1L, QuestionType.MCQ,
                            objectMapper.readTree("{\"selectedOptionIds\":[\"" + correctOptId + "\"]}"));
                } catch (Throwable t) {
                    saveErr.set(t);
                    return null;
                }
            });
            Future<AttemptSubmitResponse> submitFuture = pool.submit(() -> {
                gateA.await();
                return attemptService.submitAttempt(cand1.getId(), c1Session.attemptId(), c1Session.sessionId());
            });
            gateA.countDown();

            SaveAnswerResult saveRes = saveFuture.get();
            AttemptSubmitResponse submitRes = submitFuture.get();
            assertThat(submitRes.status()).isEqualTo(AttemptStatus.SUBMITTED);

            Attempt finalized = attemptRepository.findById(c1Session.attemptId()).orElseThrow();
            if (saveRes != null) {
                // Save committed before submit's FOR UPDATE -> score MUST reflect the saved correct answer!
                assertThat(finalized.getScore()).isEqualByComparingTo("2.00");
            } else {
                // Submit committed first -> save MUST be rejected cleanly!
                assertThat(saveErr.get()).isInstanceOf(ConflictException.class);
                assertThat(((ConflictException) saveErr.get()).getErrorCode())
                        .isEqualTo(ErrorCode.ATTEMPT_ALREADY_FINALIZED);
                assertThat(finalized.getScore()).isEqualByComparingTo("0.00");
            }
        }

        // Race B: save vs takeover (resumeAttempt) for cand2
        AttemptSessionResponse c2Session = attemptService.startAttempt(cand2.getId(), published.id());
        CountDownLatch gateB = new CountDownLatch(1);
        AtomicReference<Throwable> raceBSaveErr = new AtomicReference<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<SaveAnswerResult> saveFuture = pool.submit(() -> {
                gateB.await();
                try {
                    return attemptService.saveAnswer(
                            cand2.getId(), c2Session.attemptId(), q1.questionSnapshotId(),
                            c2Session.sessionId(), 1L, QuestionType.MCQ,
                            objectMapper.readTree("{\"selectedOptionIds\":[\"" + correctOptId + "\"]}"));
                } catch (Throwable t) {
                    raceBSaveErr.set(t);
                    return null;
                }
            });
            Future<AttemptSessionResponse> resumeFuture = pool.submit(() -> {
                gateB.await();
                return attemptService.resumeAttempt(cand2.getId(), c2Session.attemptId());
            });
            gateB.countDown();

            SaveAnswerResult saveRes = saveFuture.get();
            AttemptSessionResponse resumed = resumeFuture.get();
            assertThat(resumed.sessionId()).isNotEqualTo(c2Session.sessionId());
            assertThat(resumed.sessionEpoch()).isEqualTo(2L);

            if (saveRes == null) {
                assertThat(raceBSaveErr.get()).isInstanceOf(ConflictException.class);
                assertThat(((ConflictException) raceBSaveErr.get()).getErrorCode())
                        .isEqualTo(ErrorCode.ATTEMPT_SESSION_TAKEN_OVER);
            } else {
                assertThat(attemptAnswerRepository.findByAttemptId(c2Session.attemptId())).hasSize(1);
            }
        }
    }

    @Test
    void openStartOrSubmitTransactionForOneCandidateDoesNotBlockAnotherCandidatesStartSaveOrSubmit() throws Exception {
        Instant baseTime = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        MutableClock clock = new MutableClock(baseTime);
        AttemptService attemptService = newAttemptService(clock);

        User admin = createUser("nonblock-admin@example.com", Role.ADMIN, true);
        User candA = createUser("nonblock-candA@example.com", Role.CANDIDATE, true);
        User candB = createUser("nonblock-candB@example.com", Role.CANDIDATE, true);

        AssessmentResponse published = createAndPublish(
                admin.getId(), "Non-Blocking Assessment", 30,
                baseTime.minusSeconds(60), baseTime.plusSeconds(3600));
        invitationService.inviteCandidates(
                published.id(), List.of(candA.getEmail(), candB.getEmail()), admin.getId());

        AttemptSessionResponse candASession = attemptService.startAttempt(candA.getId(), published.id());
        var q1 = candASession.paper().questions().getFirst();
        UUID correctOptId = q1.options().getFirst().optionSnapshotId();

        // Candidate A holds FOR SHARE on assessment + FOR UPDATE on candA's attempt (simulating open start/submit tx)
        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        CountDownLatch candALocksAcquired = new CountDownLatch(1);
        CountDownLatch releaseCandATx = new CountDownLatch(1);

        try (ExecutorService pool = Executors.newSingleThreadExecutor()) {
            Future<?> candAFuture = pool.submit(() -> txTemplate.executeWithoutResult(status -> {
                assessmentRepository.findByIdForShare(published.id()).orElseThrow();
                attemptRepository.findByIdForUpdate(candASession.attemptId()).orElseThrow();
                candALocksAcquired.countDown();
                try {
                    if (!releaseCandATx.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting to release candidate A transaction");
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(ex);
                }
            }));

            assertThat(candALocksAcquired.await(5, TimeUnit.SECONDS)).isTrue();

            // While Candidate A's transaction is still open, Candidate B must be able to start, save, and submit
            // without blocking.
            try (ExecutorService candBPool = Executors.newSingleThreadExecutor()) {
                AttemptSubmitResponse candBSubmitted = candBPool.submit(() -> {
                    AttemptSessionResponse candBSession = attemptService.startAttempt(candB.getId(), published.id());
                    attemptService.saveAnswer(
                            candB.getId(), candBSession.attemptId(), q1.questionSnapshotId(),
                            candBSession.sessionId(), 1L, QuestionType.MCQ,
                            objectMapper.readTree("{\"selectedOptionIds\":[\"" + correctOptId + "\"]}"));
                    return attemptService.submitAttempt(
                            candB.getId(), candBSession.attemptId(), candBSession.sessionId());
                }).get(5, TimeUnit.SECONDS);

                assertThat(candBSubmitted.status()).isEqualTo(AttemptStatus.SUBMITTED);
            } finally {
                releaseCandATx.countDown();
            }

            candAFuture.get(5, TimeUnit.SECONDS);
        }
    }

    private User createUser(String email, Role role, boolean verified) {
        User user = new User();
        user.setEmail(email);
        user.setFullName("Test User");
        user.setPasswordHash("hashed");
        user.setRole(role);
        user.setEmailVerified(verified);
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

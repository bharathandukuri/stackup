package com.stackup.assessment_service.attempt.repository;

import com.stackup.assessment_service.assessment.model.Assessment;
import com.stackup.assessment_service.assessment.model.AssessmentOptionSnapshot;
import com.stackup.assessment_service.assessment.model.AssessmentQuestionSnapshot;
import com.stackup.assessment_service.assessment.model.AssessmentStatus;
import com.stackup.assessment_service.assessment.repository.AssessmentQuestionSnapshotRepository;
import com.stackup.assessment_service.assessment.repository.AssessmentRepository;
import com.stackup.assessment_service.assessment.service.AssessmentAttemptGuard;
import com.stackup.assessment_service.attempt.dto.AdminAttemptFilterStatus;
import com.stackup.assessment_service.attempt.model.AnswerGradingStatus;
import com.stackup.assessment_service.attempt.model.Attempt;
import com.stackup.assessment_service.attempt.model.AttemptAnswer;
import com.stackup.assessment_service.attempt.model.AttemptStatus;
import com.stackup.assessment_service.attempt.model.QuestionType;
import com.stackup.assessment_service.attempt.repository.AttemptAnswerRepositoryCustom.AnswerGradingUpdate;
import com.stackup.assessment_service.attempt.repository.AttemptAnswerRepositoryCustom.UpsertAnswerOutcome;
import com.stackup.assessment_service.attempt.service.InvitationAttemptLookup;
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
import org.springframework.data.domain.PageRequest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AttemptRepositoryIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private AssessmentRepository assessmentRepository;

    @Autowired
    private AssessmentQuestionSnapshotRepository snapshotRepository;

    @Autowired
    private McqRepository mcqRepository;

    @Autowired
    private AttemptRepository attemptRepository;

    @Autowired
    private AttemptAnswerRepository attemptAnswerRepository;

    @Autowired
    private com.stackup.assessment_service.attempt.repository.AssessmentInvitationRepository invitationRepository;

    @Autowired
    private AssessmentAttemptGuard attemptGuard;

    @Autowired
    private InvitationAttemptLookup invitationAttemptLookup;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void partialUniqueIndexAllowsResetHistoryAndBlocksDuplicateActiveAttempts() {
        Assessment assessment = savePublishedAssessment("Unique Attempt Assessment");
        User candidate = saveCandidate("cand-unique@example.com");

        // Prior RESET attempt preserving termination_reason audit history
        Attempt resetFromTerminated = newAttempt(assessment.getId(), candidate, 1, AttemptStatus.RESET);
        Instant now = Instant.now();
        resetFromTerminated.setActiveSessionId(null);
        resetFromTerminated.setFinalizedAt(now.minusSeconds(120));
        resetFromTerminated.setTerminatedAt(now.minusSeconds(120));
        resetFromTerminated.setTerminationReason("Tab switch policy violation");
        resetFromTerminated.setResetAt(now.minusSeconds(60));
        attemptRepository.saveAndFlush(resetFromTerminated);

        // New IN_PROGRESS attempt #2 succeeds
        assertThat(attemptRepository.nextAttemptNumber(assessment.getId(), candidate.getId())).isEqualTo(2);
        Attempt active = newAttempt(assessment.getId(), candidate, 2, AttemptStatus.IN_PROGRESS);
        attemptRepository.saveAndFlush(active);

        // Second non-RESET attempt for same (assessment, user) fails partial unique index
        Attempt duplicate = newAttempt(assessment.getId(), candidate, 3, AttemptStatus.IN_PROGRESS);
        assertThatThrownBy(() -> attemptRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void databaseConstraintsRejectContradictoryAttemptAndAssessmentStates() {
        Assessment published = savePublishedAssessment("Constraint Check");
        Assessment draft = new Assessment();
        draft.setTitle("Draft Assessment");
        draft.setStatus(AssessmentStatus.DRAFT);
        draft.setDurationMinutes(30);
        Assessment savedDraft = assessmentRepository.saveAndFlush(draft);

        User candidate = saveCandidate("cand-constraints@example.com");

        // IN_PROGRESS without active_session_id -> fails
        Attempt missingSession = newAttempt(published.getId(), candidate, 1, AttemptStatus.IN_PROGRESS);
        missingSession.setActiveSessionId(null);
        assertThatThrownBy(() -> attemptRepository.saveAndFlush(missingSession))
                .isInstanceOf(DataIntegrityViolationException.class);

        // SUBMITTED with active_session_id still set -> fails
        Attempt submittedWithSession = newAttempt(published.getId(), candidate, 1, AttemptStatus.SUBMITTED);
        submittedWithSession.setSubmittedAt(Instant.now());
        submittedWithSession.setFinalizedAt(Instant.now());
        assertThatThrownBy(() -> attemptRepository.saveAndFlush(submittedWithSession))
                .isInstanceOf(DataIntegrityViolationException.class);

        // TERMINATED without termination_reason -> fails
        Attempt terminatedNoReason = newAttempt(published.getId(), candidate, 1, AttemptStatus.TERMINATED);
        terminatedNoReason.setActiveSessionId(null);
        terminatedNoReason.setFinalizedAt(Instant.now());
        terminatedNoReason.setTerminatedAt(Instant.now());
        terminatedNoReason.setTerminationReason("   ");
        assertThatThrownBy(() -> attemptRepository.saveAndFlush(terminatedNoReason))
                .isInstanceOf(DataIntegrityViolationException.class);

        // stopped_at on DRAFT assessment -> fails
        savedDraft.setStoppedAt(Instant.now());
        assertThatThrownBy(() -> assessmentRepository.saveAndFlush(savedDraft))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void upsertAnswerSupportsClearingEmptySelectionStaleCheckAndEnforcesSameAssessment() {
        UUID topicId = saveTopic("Attempt Repo Topic");
        Mcq mcqA = saveMcq(topicId, "Prompt A");
        Mcq mcqB = saveMcq(topicId, "Prompt B");

        Assessment assessmentA = savePublishedAssessment("Assessment A");
        Assessment assessmentB = savePublishedAssessment("Assessment B");
        AssessmentQuestionSnapshot snapA = addSnapshot(assessmentA.getId(), mcqA, 0);
        AssessmentQuestionSnapshot snapB = addSnapshot(assessmentB.getId(), mcqB, 0);

        User candidate = saveCandidate("cand-answers@example.com");
        Attempt attemptA = attemptRepository.saveAndFlush(
                newAttempt(assessmentA.getId(), candidate, 1, AttemptStatus.IN_PROGRESS));

        Instant now = Instant.now();
        String selectedPayload = "{\"selectedOptionIds\":[\"opt-1\"]}";
        String clearedPayload = "{\"selectedOptionIds\":[]}";

        // Save initial selection at (epoch=1, seq=1)
        assertThat(attemptAnswerRepository.upsertAnswerIfNewer(
                attemptA.getId(), snapA.getId(), QuestionType.MCQ, selectedPayload, 1L, 1L, now))
                .isEqualTo(UpsertAnswerOutcome.APPLIED);

        // Clear answer (empty selection) at (epoch=1, seq=2)
        assertThat(attemptAnswerRepository.upsertAnswerIfNewer(
                attemptA.getId(), snapA.getId(), QuestionType.MCQ, clearedPayload, 1L, 2L, now.plusSeconds(1)))
                .isEqualTo(UpsertAnswerOutcome.APPLIED);

        AttemptAnswer saved = attemptAnswerRepository.findByAttemptId(attemptA.getId()).getFirst();
        assertThat(saved.getAnswerPayload()).contains("[]");
        assertThat(saved.getClientSeq()).isEqualTo(2L);

        // Older sequence (1, 1) does not overwrite cleared selection
        assertThat(attemptAnswerRepository.upsertAnswerIfNewer(
                attemptA.getId(), snapA.getId(), QuestionType.MCQ, selectedPayload, 1L, 1L, now.plusSeconds(2)))
                .isEqualTo(UpsertAnswerOutcome.STALE_OR_DUPLICATE);
        assertThat(attemptAnswerRepository.findByAttemptId(attemptA.getId()).getFirst().getAnswerPayload())
                .contains("[]");

        // Exact retry matches via jsonb equality; mismatched payload does not
        assertThat(attemptAnswerRepository.matchesExistingAnswer(
                attemptA.getId(), snapA.getId(), 1L, 2L, "{ \"selectedOptionIds\" : [] }"))
                .isTrue();
        assertThat(attemptAnswerRepository.matchesExistingAnswer(
                attemptA.getId(), snapA.getId(), 1L, 2L, selectedPayload))
                .isFalse();

        // Cross-assessment question is rejected by upsert query
        assertThat(attemptAnswerRepository.upsertAnswerIfNewer(
                attemptA.getId(), snapB.getId(), QuestionType.MCQ, selectedPayload, 1L, 3L, now.plusSeconds(3)))
                .isEqualTo(UpsertAnswerOutcome.QUESTION_NOT_IN_ASSESSMENT);

        // Cross-assessment direct DB insert is also blocked by composite FK constraint
        AttemptAnswer crossAssessment = new AttemptAnswer();
        crossAssessment.setAttemptId(attemptA.getId());
        crossAssessment.setAssessmentId(assessmentA.getId());
        crossAssessment.setQuestionSnapshotId(snapB.getId());
        crossAssessment.setQuestionType(QuestionType.MCQ);
        crossAssessment.setAnswerPayload(selectedPayload);
        crossAssessment.setSessionEpoch(1L);
        crossAssessment.setClientSeq(3L);
        assertThatThrownBy(() -> attemptAnswerRepository.saveAndFlush(crossAssessment))
                .isInstanceOf(DataIntegrityViolationException.class);

        // Batch grading update supports negative marks_awarded
        int graded = attemptAnswerRepository.batchUpdateGradingResults(
                List.of(new AnswerGradingUpdate(saved.getId(), AnswerGradingStatus.GRADED, new BigDecimal("-0.50"))),
                now.plusSeconds(4));
        assertThat(graded).isEqualTo(1);
        assertThat(attemptAnswerRepository.findById(saved.getId()).orElseThrow().getMarksAwarded())
                .isEqualByComparingTo("-0.50");
    }

    @Test
    void guardsAndExpiryQueriesReflectAttemptResetAndStopState() {
        Assessment assessment = savePublishedAssessment("Guard & Expiry");
        User cand1 = saveCandidate("GuardOne@Example.com");
        User cand2 = saveCandidate("guardtwo@example.com");

        assertThat(attemptGuard.hasAttempts(assessment.getId())).isFalse();
        assertThat(invitationAttemptLookup.hasAttempt(assessment.getId(), "guardone@example.com")).isFalse();
        assertThat(invitationAttemptLookup.isStopped(assessment.getId())).isFalse();

        // RESET attempt blocks assessment unpublish/delete via AssessmentAttemptGuard,
        // while InvitationAttemptLookup.hasAttempt ignores RESET so invitation can still be managed
        Attempt resetAttempt = newAttempt(assessment.getId(), cand1, 1, AttemptStatus.RESET);
        resetAttempt.setActiveSessionId(null);
        resetAttempt.setFinalizedAt(Instant.now().minusSeconds(60));
        resetAttempt.setResetAt(Instant.now().minusSeconds(30));
        attemptRepository.saveAndFlush(resetAttempt);

        assertThat(attemptGuard.hasAttempts(assessment.getId())).isTrue();
        assertThat(invitationAttemptLookup.hasAttempt(assessment.getId(), "GUARDONE@example.com")).isFalse();

        // Active IN_PROGRESS attempt makes hasAttempt true and appears in expiry & stop lock queries
        Instant pastDeadline = Instant.now().minusSeconds(15);
        Attempt expiredInProgress = newAttempt(assessment.getId(), cand1, 2, AttemptStatus.IN_PROGRESS);
        expiredInProgress.setDeadlineAt(pastDeadline);
        Attempt activeFuture = newAttempt(assessment.getId(), cand2, 1, AttemptStatus.IN_PROGRESS);
        activeFuture.setDeadlineAt(Instant.now().plusSeconds(600));
        attemptRepository.saveAllAndFlush(List.of(expiredInProgress, activeFuture));

        assertThat(invitationAttemptLookup.hasAttempt(assessment.getId(), "guardone@example.com")).isTrue();
        assertThat(attemptRepository.findExpiredInProgressIds(Instant.now().minusSeconds(5), 10))
                .containsExactly(expiredInProgress.getId());

        List<Attempt> lockedInProgress = transactionTemplate.execute(
                s -> attemptRepository.findAllInProgressByAssessmentIdForUpdate(assessment.getId()));
        assertThat(lockedInProgress).hasSize(2);

        assessment.setStoppedAt(Instant.now());
        assessmentRepository.saveAndFlush(assessment);
        assertThat(invitationAttemptLookup.isStopped(assessment.getId())).isTrue();
    }

    private Assessment savePublishedAssessment(String title) {
        Instant now = Instant.now();
        Assessment assessment = new Assessment();
        assessment.setTitle(title);
        assessment.setStatus(AssessmentStatus.PUBLISHED);
        assessment.setDurationMinutes(30);
        assessment.setStartsAt(now.minus(1, ChronoUnit.HOURS));
        assessment.setEndsAt(now.plus(4, ChronoUnit.HOURS));
        assessment.setPublishedAt(now.minus(30, ChronoUnit.MINUTES));
        return assessmentRepository.saveAndFlush(assessment);
    }

    private User saveCandidate(String email) {
        User user = new User();
        user.setEmail(email);
        user.setFullName("Candidate");
        user.setPasswordHash("hashed");
        user.setRole(Role.CANDIDATE);
        user.setEmailVerified(true);
        user.setEnabled(true);
        return userRepository.saveAndFlush(user);
    }

    private Attempt newAttempt(UUID assessmentId, User candidate, int number, AttemptStatus status) {
        Instant now = Instant.now();
        Attempt attempt = new Attempt();
        attempt.setAssessmentId(assessmentId);
        attempt.setUserId(candidate.getId());
        attempt.setCandidateEmail(candidate.getEmail().toLowerCase());
        attempt.setAttemptNumber(number);
        attempt.setStatus(status);
        attempt.setStartedAt(now.minusSeconds(300));
        attempt.setDeadlineAt(now.plusSeconds(1500));
        attempt.setActiveSessionId(UUID.randomUUID());
        attempt.setSessionEpoch(1L);
        return attempt;
    }

    @Test
    void findAdminAttemptsPageFiltersByStatusAndEscapedSearchAndPaginates() {
        User u1 = saveCandidate("alpha_100%@example.com");
        User u2 = saveCandidate("alphaX100Y@example.com");
        User u3 = saveCandidate("beta@example.com");
        User u4 = saveCandidate("notstarted@example.com");
        Assessment assessment = savePublishedAssessment("Admin Page Quiz");

        // Invite u4 (registered) and an unregistered email -> both should appear as NOT_STARTED
        saveSentInvitation(assessment.getId(), u4.getEmail());
        saveSentInvitation(assessment.getId(), "external-invite@example.com");

        Attempt a1 = newAttempt(assessment.getId(), u1, 1, AttemptStatus.IN_PROGRESS);
        attemptRepository.saveAndFlush(a1);

        Attempt a2 = newAttempt(assessment.getId(), u2, 1, AttemptStatus.SUBMITTED);
        a2.setActiveSessionId(null);
        a2.setSubmittedAt(Instant.now());
        a2.setFinalizedAt(Instant.now());
        attemptRepository.saveAndFlush(a2);

        Attempt a3 = newAttempt(assessment.getId(), u3, 1, AttemptStatus.IN_PROGRESS);
        attemptRepository.saveAndFlush(a3);

        // Escaped % and _ must match literally, not as wildcards
        var literalPage = attemptRepository.findAdminAttemptsPage(
                assessment.getId(), null, "alpha_100%", PageRequest.of(0, 10));
        assertThat(literalPage.getTotalElements()).isEqualTo(1);
        assertThat(literalPage.getContent().getFirst().candidateEmail()).isEqualTo("alpha_100%@example.com");

        // Status filter: NOT_STARTED
        var notStartedPage = attemptRepository.findAdminAttemptsPage(
                assessment.getId(), AdminAttemptFilterStatus.NOT_STARTED, null, PageRequest.of(0, 10));
        assertThat(notStartedPage.getTotalElements()).isEqualTo(2);
        assertThat(notStartedPage.getContent())
                .anySatisfy(row -> {
                    assertThat(row.candidateEmail()).isEqualTo("notstarted@example.com");
                    assertThat(row.candidateName()).isEqualTo("Candidate");
                    assertThat(row.attemptId()).isNull();
                })
                .anySatisfy(row -> {
                    assertThat(row.candidateEmail()).isEqualTo("external-invite@example.com");
                    assertThat(row.candidateName()).isNull();
                });

        // Status filter: SUBMITTED
        var submittedPage = attemptRepository.findAdminAttemptsPage(
                assessment.getId(), AdminAttemptFilterStatus.SUBMITTED, null, PageRequest.of(0, 10));
        assertThat(submittedPage.getTotalElements()).isEqualTo(1);
        assertThat(submittedPage.getContent().getFirst().attemptId()).isEqualTo(a2.getId());

        // Counts include NOT_STARTED + attempt statuses
        var counts = attemptRepository.findAdminAttemptCounts(assessment.getId());
        assertThat(counts.notStartedCount()).isEqualTo(2);
        assertThat(counts.inProgressCount()).isEqualTo(2);
        assertThat(counts.submittedCount()).isEqualTo(1);

        // Pagination across combined 5 rows
        var page0 = attemptRepository.findAdminAttemptsPage(
                assessment.getId(), null, null, PageRequest.of(0, 3));
        var page1 = attemptRepository.findAdminAttemptsPage(
                assessment.getId(), null, null, PageRequest.of(1, 3));
        assertThat(page0.getTotalElements()).isEqualTo(5);
        assertThat(page0.getContent()).hasSize(3);
        assertThat(page0.hasNext()).isTrue();
        assertThat(page1.getContent()).hasSize(2);
        assertThat(page1.hasNext()).isFalse();
    }

    @Test
    void countAnsweredByAttemptIdCountsOnlyNonEmptySelectionsForThatAttempt() {
        Assessment assessment = savePublishedAssessment("Answered Count Quiz");
        UUID topicId = saveTopic("Count Topic");
        Mcq mcq1 = saveMcq(topicId, "Count Q1");
        Mcq mcq2 = saveMcq(topicId, "Count Q2");
        Mcq mcq3 = saveMcq(topicId, "Count Q3");
        AssessmentQuestionSnapshot snap1 = addSnapshot(assessment.getId(), mcq1, 0);
        AssessmentQuestionSnapshot snap2 = addSnapshot(assessment.getId(), mcq2, 1);
        addSnapshot(assessment.getId(), mcq3, 2);

        User cand1 = saveCandidate("count-c1@example.com");
        User cand2 = saveCandidate("count-c2@example.com");
        Attempt a1 = attemptRepository.saveAndFlush(newAttempt(assessment.getId(), cand1, 1, AttemptStatus.IN_PROGRESS));
        Attempt a2 = attemptRepository.saveAndFlush(newAttempt(assessment.getId(), cand2, 1, AttemptStatus.IN_PROGRESS));

        Instant now = Instant.now();
        // a1 has one non-empty selection (snap1) and one cleared/empty selection (snap2)
        attemptAnswerRepository.upsertAnswerIfNewer(
                a1.getId(), snap1.getId(), QuestionType.MCQ,
                "{\"selectedOptionIds\":[\"" + snap1.getOptions().getFirst().getId() + "\"]}",
                1L, 1L, now);
        attemptAnswerRepository.upsertAnswerIfNewer(
                a1.getId(), snap2.getId(), QuestionType.MCQ,
                "{\"selectedOptionIds\":[]}",
                1L, 2L, now);
        // a2 has its own answer on snap1; must not affect a1
        attemptAnswerRepository.upsertAnswerIfNewer(
                a2.getId(), snap1.getId(), QuestionType.MCQ,
                "{\"selectedOptionIds\":[\"" + snap1.getOptions().getFirst().getId() + "\"]}",
                1L, 1L, now);

        assertThat(attemptAnswerRepository.countAnsweredByAttemptId(a1.getId())).isEqualTo(1);
        assertThat(attemptAnswerRepository.countAnsweredByAttemptId(a2.getId())).isEqualTo(1);
    }

    private void saveSentInvitation(UUID assessmentId, String email) {
        var inv = new com.stackup.assessment_service.attempt.model.AssessmentInvitation();
        inv.setAssessmentId(assessmentId);
        inv.setEmail(email);
        inv.setInvitedAt(Instant.now());
        inv.setDeliveryStatus(com.stackup.assessment_service.attempt.model.InvitationDeliveryStatus.SENT);
        inv.setLastSentAt(Instant.now());
        invitationRepository.saveAndFlush(inv);
    }

    private UUID saveTopic(String name) {
        Topic topic = new Topic();
        topic.setName(name);
        topic.setSlug(UUID.randomUUID().toString());
        return topicRepository.saveAndFlush(topic).getId();
    }

    private Mcq saveMcq(UUID topicId, String prompt) {
        Mcq mcq = new Mcq();
        mcq.setTopicId(topicId);
        mcq.setPromptMarkdown(prompt);
        mcq.setDifficulty(McqDifficulty.EASY);
        mcq.setSelectionMode(McqSelectionMode.SINGLE);
        mcq.setStatus(McqStatus.PUBLISHED);
        McqOption o1 = new McqOption();
        o1.setOptionOrder(0);
        o1.setLabelMarkdown("Option 1");
        o1.setCorrect(true);
        McqOption o2 = new McqOption();
        o2.setOptionOrder(1);
        o2.setLabelMarkdown("Option 2");
        o2.setCorrect(false);
        mcq.replaceOptions(List.of(o1, o2));
        return mcqRepository.saveAndFlush(mcq);
    }

    private AssessmentQuestionSnapshot addSnapshot(UUID assessmentId, Mcq mcq, int order) {
        AssessmentQuestionSnapshot snap = new AssessmentQuestionSnapshot();
        snap.setAssessmentId(assessmentId);
        snap.setSourceMcqId(mcq.getId());
        snap.setQuestionOrder(order);
        snap.setMarks(BigDecimal.ONE);
        snap.setNegativeMarks(new BigDecimal("0.50"));
        snap.setPromptMarkdown(mcq.getPromptMarkdown());
        snap.setDifficulty(mcq.getDifficulty());
        snap.setSelectionMode(mcq.getSelectionMode());
        AssessmentOptionSnapshot opt = new AssessmentOptionSnapshot();
        opt.setOptionOrder(0);
        opt.setLabelMarkdown("Option 1");
        opt.setCorrect(true);
        snap.replaceOptions(List.of(opt));
        return snapshotRepository.saveAndFlush(snap);
    }
}

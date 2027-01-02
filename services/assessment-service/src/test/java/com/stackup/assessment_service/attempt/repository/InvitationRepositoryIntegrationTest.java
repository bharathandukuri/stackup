package com.stackup.assessment_service.attempt.repository;

import com.stackup.assessment_service.assessment.model.Assessment;
import com.stackup.assessment_service.assessment.model.AssessmentOptionSnapshot;
import com.stackup.assessment_service.assessment.model.AssessmentQuestionSnapshot;
import com.stackup.assessment_service.assessment.model.AssessmentStatus;
import com.stackup.assessment_service.assessment.repository.AssessmentQuestionSnapshotRepository;
import com.stackup.assessment_service.assessment.repository.AssessmentRepository;
import com.stackup.assessment_service.attempt.model.AssessmentInvitation;
import com.stackup.assessment_service.attempt.model.InvitationDeliveryStatus;
import com.stackup.assessment_service.attempt.model.InvitationEmailOutbox;
import com.stackup.assessment_service.attempt.model.OutboxStatus;
import com.stackup.assessment_service.attempt.repository.AssessmentInvitationRepositoryCustom.AssessmentInvitationRow;
import com.stackup.assessment_service.attempt.repository.AssessmentInvitationRepositoryCustom.CandidateInvitationRow;
import com.stackup.assessment_service.attempt.repository.AssessmentInvitationRepositoryCustom.CandidatePreflightRow;
import com.stackup.assessment_service.attempt.repository.AssessmentInvitationRepositoryCustom.InvitationActiveFilter;
import com.stackup.assessment_service.attempt.repository.AssessmentInvitationRepositoryCustom.InvitationFilter;
import com.stackup.assessment_service.attempt.repository.AssessmentInvitationRepositoryCustom.InvitationSummaryCounts;
import com.stackup.assessment_service.attempt.repository.InvitationEmailOutboxRepositoryCustom.ClaimedOutboxItem;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InvitationRepositoryIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private AssessmentRepository assessmentRepository;

    @Autowired
    private AssessmentQuestionSnapshotRepository snapshotRepository;

    @Autowired
    private McqRepository mcqRepository;

    @Autowired
    private AssessmentInvitationRepository invitationRepository;

    @Autowired
    private InvitationEmailOutboxRepository outboxRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void enforcesCaseInsensitiveUniqueInvitationPerAssessment() {
        Assessment assessment = saveAssessment("Java Basics", AssessmentStatus.PUBLISHED);
        saveInvitation(assessment.getId(), "candidate@example.com", InvitationDeliveryStatus.PENDING, null);

        AssessmentInvitation duplicateUpper = new AssessmentInvitation();
        duplicateUpper.setAssessmentId(assessment.getId());
        duplicateUpper.setEmail("Candidate@Example.COM");
        duplicateUpper.setDeliveryStatus(InvitationDeliveryStatus.PENDING);

        assertThatThrownBy(() -> invitationRepository.saveAndFlush(duplicateUpper))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void filtersInvitationsWithEscapedSearchStatusDeliveryAndCounts() {
        Assessment assessment = saveAssessment("Search Test", AssessmentStatus.PUBLISHED);
        User alice = saveUser("alice_100%@example.com", "Alice 100% Smith", Role.CANDIDATE, true);
        saveUser("bob@example.com", "Bob Jones", Role.CANDIDATE, false);

        Instant now = Instant.now();
        saveInvitation(assessment.getId(), alice.getEmail(), InvitationDeliveryStatus.SENT, null);
        saveInvitation(assessment.getId(), "bob@example.com", InvitationDeliveryStatus.FAILED, null);
        saveInvitation(assessment.getId(), "charlie@example.com", InvitationDeliveryStatus.PENDING, now);

        Page<AssessmentInvitationRow> escapedSearch = invitationRepository.findInvitationPage(
                assessment.getId(),
                new InvitationFilter(InvitationActiveFilter.ACTIVE, InvitationDeliveryStatus.SENT, "100%"),
                PageRequest.of(0, 20));
        assertThat(escapedSearch.getTotalElements()).isEqualTo(1);
        assertThat(escapedSearch.getContent().getFirst().email()).isEqualTo(alice.getEmail());
        assertThat(escapedSearch.getContent().getFirst().userFullName()).isEqualTo("Alice 100% Smith");
        assertThat(escapedSearch.getContent().getFirst().userEmailVerified()).isTrue();

        Page<AssessmentInvitationRow> underscoreSearch = invitationRepository.findInvitationPage(
                assessment.getId(),
                new InvitationFilter(InvitationActiveFilter.ALL, null, "_100%"),
                PageRequest.of(0, 20));
        assertThat(underscoreSearch.getTotalElements()).isEqualTo(1);

        Page<AssessmentInvitationRow> revokedOnly = invitationRepository.findInvitationPage(
                assessment.getId(),
                new InvitationFilter(InvitationActiveFilter.REVOKED, null, null),
                PageRequest.of(0, 20));
        assertThat(revokedOnly.getTotalElements()).isEqualTo(1);
        assertThat(revokedOnly.getContent().getFirst().email()).isEqualTo("charlie@example.com");

        InvitationSummaryCounts counts = invitationRepository.countSummaryByAssessmentId(assessment.getId());
        assertThat(counts.activeCount()).isEqualTo(2);
        assertThat(counts.revokedCount()).isEqualTo(1);
        assertThat(counts.sentCount()).isEqualTo(1);
        assertThat(counts.failedCount()).isEqualTo(1);
        assertThat(counts.pendingCount()).isEqualTo(0);
    }

    @Test
    void candidateQueriesReturnOnlyActivePublishedInvitationsAndAggregateSnapshotTotals() {
        UUID topicId = saveTopic("Systems");
        Mcq mcq1 = saveMcq(topicId, "Prompt 1");
        Mcq mcq2 = saveMcq(topicId, "Prompt 2");

        Assessment published = saveAssessment("Published Live", AssessmentStatus.PUBLISHED);
        addSnapshot(published.getId(), mcq1, 0, new BigDecimal("2.00"));
        addSnapshot(published.getId(), mcq2, 1, new BigDecimal("3.50"));

        Assessment draft = saveAssessment("Hidden Draft", AssessmentStatus.DRAFT);
        Assessment archived = saveAssessment("Hidden Archived", AssessmentStatus.ARCHIVED);
        Assessment revokedAssessment = saveAssessment("Revoked Published", AssessmentStatus.PUBLISHED);

        saveInvitation(published.getId(), "cand@example.com", InvitationDeliveryStatus.SENT, null);
        saveInvitation(draft.getId(), "cand@example.com", InvitationDeliveryStatus.SENT, null);
        saveInvitation(archived.getId(), "cand@example.com", InvitationDeliveryStatus.SENT, null);
        saveInvitation(revokedAssessment.getId(), "cand@example.com", InvitationDeliveryStatus.SENT, Instant.now());

        Page<CandidateInvitationRow> page = invitationRepository.findCandidateInvitationsPage(
                "CAND@example.com",
                PageRequest.of(0, 10));
        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(page.getContent().getFirst().assessmentId()).isEqualTo(published.getId());
        assertThat(page.getContent().getFirst().resultReleasePolicy())
                .isEqualTo(com.stackup.assessment_service.assessment.model.ResultReleasePolicy.AFTER_WINDOW_ENDS);

        Optional<CandidatePreflightRow> preflight = invitationRepository.findCandidatePreflight(
                published.getId(), "cand@example.com");
        assertThat(preflight).isPresent();
        assertThat(preflight.get().questionCount()).isEqualTo(2);
        assertThat(preflight.get().totalMarks()).isEqualByComparingTo("5.50");

        assertThat(invitationRepository.findCandidatePreflight(draft.getId(), "cand@example.com")).isEmpty();
        assertThat(invitationRepository.findCandidatePreflight(revokedAssessment.getId(), "cand@example.com")).isEmpty();
    }

    @Test
    void outboxClaimSkipsLockedRowsAndReclaimsExpiredLeases() {
        Assessment assessment = saveAssessment("Outbox Claim Test", AssessmentStatus.PUBLISHED);
        AssessmentInvitation inv1 = saveInvitation(assessment.getId(), "one@example.com", InvitationDeliveryStatus.PENDING, null);
        AssessmentInvitation inv2 = saveInvitation(assessment.getId(), "two@example.com", InvitationDeliveryStatus.PENDING, null);
        AssessmentInvitation inv3 = saveInvitation(assessment.getId(), "three@example.com", InvitationDeliveryStatus.PENDING, null);

        Instant now = Instant.now();
        saveOutbox(inv1.getId(), assessment.getId(), inv1.getEmail(), OutboxStatus.PENDING, now.minusSeconds(10), null, null);
        InvitationEmailOutbox expiredLease = saveOutbox(
                inv2.getId(), assessment.getId(), inv2.getEmail(), OutboxStatus.PROCESSING,
                now.minusSeconds(30), "dead-worker", now.minusSeconds(5));
        saveOutbox(inv3.getId(), assessment.getId(), inv3.getEmail(), OutboxStatus.PENDING, now.plusSeconds(60), null, null);

        List<ClaimedOutboxItem> claimed = transactionTemplate.execute(
                s -> outboxRepository.claimNextBatch("worker-a", 10, now, now.plusSeconds(60)));
        assertThat(claimed).extracting(ClaimedOutboxItem::invitationId)
                .containsExactlyInAnyOrder(inv1.getId(), inv2.getId());

        InvitationEmailOutbox reloadedExpired = outboxRepository.findById(expiredLease.getId()).orElseThrow();
        assertThat(reloadedExpired.getLockedBy()).isEqualTo("worker-a");
        assertThat(reloadedExpired.getStatus()).isEqualTo(OutboxStatus.PROCESSING);
    }

    @Test
    void unpublishHelperSkipsPendingOutboxAndMarksPendingInvitationsNotSent() {
        Assessment assessment = saveAssessment("Unpublish Helper", AssessmentStatus.PUBLISHED);
        AssessmentInvitation invPending = saveInvitation(
                assessment.getId(), "pending@example.com", InvitationDeliveryStatus.PENDING, null);
        AssessmentInvitation invAlreadySent = saveInvitation(
                assessment.getId(), "sent@example.com", InvitationDeliveryStatus.SENT, null);
        invAlreadySent.setLastSentAt(Instant.now().minusSeconds(60));
        invitationRepository.saveAndFlush(invAlreadySent);

        Instant now = Instant.now();
        InvitationEmailOutbox pendingOutbox = saveOutbox(
                invPending.getId(), assessment.getId(), invPending.getEmail(),
                OutboxStatus.PENDING, now, null, null);

        transactionTemplate.executeWithoutResult(s -> {
            outboxRepository.skipPendingByAssessmentId(assessment.getId(), "Assessment unpublished before send", now);
            invitationRepository.markPendingInvitationsNotSentOnUnpublish(
                    assessment.getId(), "Assessment unpublished before send; resend after republishing", now);
        });

        assertThat(outboxRepository.findById(pendingOutbox.getId()).orElseThrow().getStatus())
                .isEqualTo(OutboxStatus.SKIPPED);
        AssessmentInvitation updatedPending = invitationRepository.findById(invPending.getId()).orElseThrow();
        assertThat(updatedPending.getDeliveryStatus()).isEqualTo(InvitationDeliveryStatus.NOT_SENT);
        assertThat(updatedPending.getLastSentAt()).isNull();

        AssessmentInvitation untouchedSent = invitationRepository.findById(invAlreadySent.getId()).orElseThrow();
        assertThat(untouchedSent.getDeliveryStatus()).isEqualTo(InvitationDeliveryStatus.SENT);
        assertThat(untouchedSent.getLastSentAt()).isNotNull();

        InvitationSummaryCounts counts = invitationRepository.countSummaryByAssessmentId(assessment.getId());
        assertThat(counts.notSentCount()).isEqualTo(1);
        assertThat(counts.sentCount()).isEqualTo(1);
        assertThat(counts.pendingCount()).isEqualTo(0);
    }

    @Test
    void findsOnlyUnsentActiveInvitationsWithoutActiveOutboxEntries() {
        Assessment assessment = saveAssessment("Unsent Lookup", AssessmentStatus.PUBLISHED);
        AssessmentInvitation notSent = saveInvitation(
                assessment.getId(), "notsent@example.com", InvitationDeliveryStatus.NOT_SENT, null);
        AssessmentInvitation failed = saveInvitation(
                assessment.getId(), "failed@example.com", InvitationDeliveryStatus.FAILED, null);
        AssessmentInvitation alreadyProcessing = saveInvitation(
                assessment.getId(), "processing@example.com", InvitationDeliveryStatus.FAILED, null);
        saveOutbox(
                alreadyProcessing.getId(), assessment.getId(), alreadyProcessing.getEmail(),
                OutboxStatus.PROCESSING, Instant.now(), "worker-1", Instant.now().plusSeconds(30));
        saveInvitation(assessment.getId(), "sent@example.com", InvitationDeliveryStatus.SENT, null);
        saveInvitation(assessment.getId(), "revoked@example.com", InvitationDeliveryStatus.NOT_SENT, Instant.now());

        var targets = invitationRepository.findUnsentActiveInvitationsWithoutActiveOutbox(assessment.getId());
        assertThat(targets).extracting(AssessmentInvitationRepositoryCustom.UnsentInvitationTarget::id)
                .containsExactlyInAnyOrder(notSent.getId(), failed.getId());
    }

    private Assessment saveAssessment(String title, AssessmentStatus status) {
        Instant now = Instant.now();
        Assessment assessment = new Assessment();
        assessment.setTitle(title);
        assessment.setStatus(status);
        assessment.setDurationMinutes(30);
        assessment.setStartsAt(now.minus(1, ChronoUnit.HOURS));
        assessment.setEndsAt(now.plus(4, ChronoUnit.HOURS));
        if (status != AssessmentStatus.DRAFT) {
            assessment.setPublishedAt(now.minus(30, ChronoUnit.MINUTES));
        }
        return assessmentRepository.saveAndFlush(assessment);
    }

    private AssessmentInvitation saveInvitation(
            UUID assessmentId,
            String email,
            InvitationDeliveryStatus status,
            Instant revokedAt) {
        AssessmentInvitation invitation = new AssessmentInvitation();
        invitation.setAssessmentId(assessmentId);
        invitation.setEmail(email);
        invitation.setDeliveryStatus(status);
        invitation.setRevokedAt(revokedAt);
        return invitationRepository.saveAndFlush(invitation);
    }

    private InvitationEmailOutbox saveOutbox(
            UUID invitationId,
            UUID assessmentId,
            String email,
            OutboxStatus status,
            Instant nextOrCreated,
            String lockedBy,
            Instant leaseUntil) {
        InvitationEmailOutbox outbox = new InvitationEmailOutbox();
        outbox.setInvitationId(invitationId);
        outbox.setAssessmentId(assessmentId);
        outbox.setRecipientEmail(email);
        outbox.setStatus(status);
        outbox.setNextAttemptAt(nextOrCreated);
        outbox.setLockedBy(lockedBy);
        outbox.setLeaseUntil(leaseUntil);
        if (lockedBy != null) {
            outbox.setLockedAt(Instant.now().minusSeconds(30));
        }
        return outboxRepository.saveAndFlush(outbox);
    }

    private User saveUser(String email, String fullName, Role role, boolean verified) {
        User user = new User();
        user.setEmail(email);
        user.setFullName(fullName);
        user.setPasswordHash("hashed");
        user.setRole(role);
        user.setEmailVerified(verified);
        user.setEnabled(true);
        return userRepository.saveAndFlush(user);
    }

    private UUID saveTopic(String name) {
        Topic topic = new Topic();
        topic.setName(name);
        topic.setSlug(name.toLowerCase().replace(" ", "-"));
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
        o1.setLabelMarkdown("A");
        o1.setCorrect(true);
        McqOption o2 = new McqOption();
        o2.setOptionOrder(1);
        o2.setLabelMarkdown("B");
        o2.setCorrect(false);
        mcq.replaceOptions(List.of(o1, o2));
        return mcqRepository.saveAndFlush(mcq);
    }

    private void addSnapshot(UUID assessmentId, Mcq mcq, int order, BigDecimal marks) {
        AssessmentQuestionSnapshot snap = new AssessmentQuestionSnapshot();
        snap.setAssessmentId(assessmentId);
        snap.setSourceMcqId(mcq.getId());
        snap.setQuestionOrder(order);
        snap.setMarks(marks);
        snap.setNegativeMarks(BigDecimal.ZERO);
        snap.setPromptMarkdown(mcq.getPromptMarkdown());
        snap.setDifficulty(mcq.getDifficulty());
        snap.setSelectionMode(mcq.getSelectionMode());
        AssessmentOptionSnapshot opt = new AssessmentOptionSnapshot();
        opt.setOptionOrder(0);
        opt.setLabelMarkdown("A");
        opt.setCorrect(true);
        snap.replaceOptions(List.of(opt));
        snapshotRepository.saveAndFlush(snap);
    }
}

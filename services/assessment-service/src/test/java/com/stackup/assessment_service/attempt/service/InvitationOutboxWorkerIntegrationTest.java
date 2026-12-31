package com.stackup.assessment_service.attempt.service;

import com.stackup.assessment_service.assessment.dto.AssessmentActionRequest;
import com.stackup.assessment_service.assessment.dto.AssessmentQuestionItemRequest;
import com.stackup.assessment_service.assessment.dto.CreateAssessmentRequest;
import com.stackup.assessment_service.assessment.dto.ReplaceAssessmentQuestionsRequest;
import com.stackup.assessment_service.assessment.model.Assessment;
import com.stackup.assessment_service.assessment.repository.AssessmentRepository;
import com.stackup.assessment_service.assessment.service.AssessmentService;
import com.stackup.assessment_service.attempt.dto.BatchInviteResponse;
import com.stackup.assessment_service.attempt.model.AssessmentInvitation;
import com.stackup.assessment_service.attempt.model.InvitationDeliveryStatus;
import com.stackup.assessment_service.attempt.model.InvitationEmailOutbox;
import com.stackup.assessment_service.attempt.model.OutboxStatus;
import com.stackup.assessment_service.attempt.repository.AssessmentInvitationRepository;
import com.stackup.assessment_service.attempt.repository.InvitationEmailOutboxRepository;
import com.stackup.assessment_service.common.mail.config.InvitationOutboxProperties;
import com.stackup.assessment_service.common.mail.model.EmailTemplate;
import com.stackup.assessment_service.common.mail.service.EmailService;
import com.stackup.assessment_service.common.token.service.ActionLinkBuilder;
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
import org.springframework.mail.MailSendException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class InvitationOutboxWorkerIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private AssessmentService assessmentService;

    @Autowired
    private AssessmentRepository assessmentRepository;

    @Autowired
    private McqRepository mcqRepository;

    @Autowired
    private AssessmentInvitationService invitationService;

    @Autowired
    private AssessmentInvitationRepository invitationRepository;

    @Autowired
    private InvitationEmailOutboxRepository outboxRepository;

    @Autowired
    private ActionLinkBuilder actionLinkBuilder;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void delivers500InvitationsExactlyOnceAcrossTwoConcurrentWorkerInstances() throws Exception {
        User admin = createAdmin("outbox-500-admin@example.com");
        UUID assessmentId = createAndPublishAssessment(admin.getId(), "Scale Invite Assessment");

        List<String> emails = new ArrayList<>(500);
        for (int i = 0; i < 500; i++) {
            emails.add(String.format("candidate-%03d@example.com", i));
        }
        BatchInviteResponse response = invitationService.inviteCandidates(assessmentId, emails, admin.getId());
        assertThat(response.invitedCount()).isEqualTo(500);
        assertThat(outboxRepository.findByAssessmentIdOrderByCreatedAtAsc(assessmentId)).hasSize(500);

        Set<String> sentRecipients = ConcurrentHashMap.newKeySet();
        AtomicInteger totalCalls = new AtomicInteger();

        EmailService fakeEmailService = mock(EmailService.class);
        doAnswer(invocation -> {
            String recipient = invocation.getArgument(0);
            sentRecipients.add(recipient);
            totalCalls.incrementAndGet();
            return null;
        }).when(fakeEmailService).sendOnceStrict(anyString(), any(EmailTemplate.class));

        InvitationOutboxProperties props = fastOutboxProperties(20, 0, 5);
        InvitationOutboxWorker worker1 = newWorker(fakeEmailService, new NoOpInvitationAttemptLookup(), props, "worker-1");
        InvitationOutboxWorker worker2 = newWorker(fakeEmailService, new NoOpInvitationAttemptLookup(), props, "worker-2");

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            CountDownLatch startLatch = new CountDownLatch(1);
            Future<Integer> f1 = pool.submit(() -> runUntilDrained(worker1, startLatch));
            Future<Integer> f2 = pool.submit(() -> runUntilDrained(worker2, startLatch));
            startLatch.countDown();
            int processed1 = f1.get();
            int processed2 = f2.get();
            assertThat(processed1 + processed2).isEqualTo(500);
        }

        assertThat(totalCalls.get()).isEqualTo(500);
        assertThat(sentRecipients).hasSize(500);

        List<AssessmentInvitation> invitations = invitationRepository.findAll();
        assertThat(invitations).hasSize(500);
        assertThat(invitations).allSatisfy(inv -> {
            assertThat(inv.getDeliveryStatus()).isEqualTo(InvitationDeliveryStatus.SENT);
            assertThat(inv.getLastSentAt()).isNotNull();
            assertThat(inv.getLastDeliveryError()).isNull();
        });
        assertThat(outboxRepository.findByAssessmentIdOrderByCreatedAtAsc(assessmentId))
                .allSatisfy(entry -> assertThat(entry.getStatus()).isEqualTo(OutboxStatus.SENT));
    }

    @Test
    void recoversPendingAndExpiredProcessingEmailsAfterRestart() {
        User admin = createAdmin("outbox-restart-admin@example.com");
        UUID assessmentId = createAndPublishAssessment(admin.getId(), "Restart Recovery Assessment");

        invitationService.inviteCandidates(
                assessmentId,
                List.of("pending@example.com", "crashed-mid-flight@example.com"),
                admin.getId());

        List<InvitationEmailOutbox> rows = outboxRepository.findByAssessmentIdOrderByCreatedAtAsc(assessmentId);
        InvitationEmailOutbox midFlight = rows.stream()
                .filter(r -> r.getRecipientEmail().equals("crashed-mid-flight@example.com"))
                .findFirst()
                .orElseThrow();
        midFlight.setStatus(OutboxStatus.PROCESSING);
        midFlight.setLockedBy("old-dead-instance");
        midFlight.setLockedAt(Instant.now().minusSeconds(120));
        midFlight.setLeaseUntil(Instant.now().minusSeconds(10));
        outboxRepository.saveAndFlush(midFlight);

        List<String> sent = new ArrayList<>();
        EmailService fakeEmailService = mock(EmailService.class);
        doAnswer(invocation -> {
            sent.add(invocation.getArgument(0));
            return null;
        }).when(fakeEmailService).sendOnceStrict(anyString(), any(EmailTemplate.class));

        InvitationOutboxWorker freshWorker = newWorker(
                fakeEmailService,
                new NoOpInvitationAttemptLookup(),
                fastOutboxProperties(10, 0, 5),
                "restarted-worker");

        int processed = freshWorker.processNextBatch();
        assertThat(processed).isEqualTo(2);
        assertThat(sent).containsExactlyInAnyOrder("pending@example.com", "crashed-mid-flight@example.com");

        for (AssessmentInvitation inv : invitationRepository.findAll()) {
            assertThat(inv.getDeliveryStatus()).isEqualTo(InvitationDeliveryStatus.SENT);
            assertThat(inv.getLastSentAt()).isNotNull();
        }
    }

    @Test
    void retriesWithBackoffOnSmtpFailureAndMarksFailedWithoutSettingLastSentAt() throws Exception {
        User admin = createAdmin("outbox-retry-admin@example.com");
        UUID assessmentId = createAndPublishAssessment(admin.getId(), "Retry Assessment");

        BatchInviteResponse batch = invitationService.inviteCandidates(
                assessmentId,
                List.of("flaky@example.com", "always-fails@example.com"),
                admin.getId());
        UUID flakyInvId = batch.invitations().stream()
                .filter(i -> i.email().equals("flaky@example.com"))
                .findFirst().orElseThrow().id();
        UUID failingInvId = batch.invitations().stream()
                .filter(i -> i.email().equals("always-fails@example.com"))
                .findFirst().orElseThrow().id();

        for (InvitationEmailOutbox row : outboxRepository.findByAssessmentIdOrderByCreatedAtAsc(assessmentId)) {
            row.setMaxAttempts(3);
            outboxRepository.saveAndFlush(row);
        }

        AtomicInteger flakyAttempts = new AtomicInteger();
        EmailService fakeEmailService = mock(EmailService.class);
        doAnswer(invocation -> {
            String recipient = invocation.getArgument(0);
            if ("flaky@example.com".equals(recipient)) {
                int attempt = flakyAttempts.incrementAndGet();
                if (attempt < 3) {
                    throw new MailSendException("SMTP 421 temporary failure #" + attempt);
                }
                return null;
            }
            throw new MailSendException("SMTP 550 mailbox unavailable");
        }).when(fakeEmailService).sendOnceStrict(anyString(), any(EmailTemplate.class));

        InvitationOutboxProperties props = fastOutboxProperties(10, 0, 3);
        props.setInitialBackoff(Duration.ofMillis(20));
        props.setBackoffMultiplier(2.0);
        props.setMaxBackoff(Duration.ofMillis(100));

        InvitationOutboxWorker worker = newWorker(
                fakeEmailService, new NoOpInvitationAttemptLookup(), props, "retry-worker");

        // Attempt 1: both fail -> back to PENDING, lastSentAt remains null
        assertThat(worker.processNextBatch()).isEqualTo(2);
        AssessmentInvitation flakyAfter1 = invitationRepository.findById(flakyInvId).orElseThrow();
        assertThat(flakyAfter1.getDeliveryStatus()).isEqualTo(InvitationDeliveryStatus.PENDING);
        assertThat(flakyAfter1.getLastSentAt()).isNull();
        assertThat(flakyAfter1.getLastDeliveryError()).contains("SMTP 421");

        // Wait past backoff window and run Attempt 2
        Thread.sleep(30);
        assertThat(worker.processNextBatch()).isEqualTo(2);
        assertThat(invitationRepository.findById(flakyInvId).orElseThrow().getLastSentAt()).isNull();

        // Wait past doubled backoff window (40ms) and run Attempt 3
        Thread.sleep(55);
        assertThat(worker.processNextBatch()).isEqualTo(2);

        AssessmentInvitation flakyFinal = invitationRepository.findById(flakyInvId).orElseThrow();
        assertThat(flakyFinal.getDeliveryStatus()).isEqualTo(InvitationDeliveryStatus.SENT);
        assertThat(flakyFinal.getLastSentAt()).isNotNull();
        assertThat(flakyFinal.getLastDeliveryError()).isNull();

        AssessmentInvitation failedFinal = invitationRepository.findById(failingInvId).orElseThrow();
        assertThat(failedFinal.getDeliveryStatus()).isEqualTo(InvitationDeliveryStatus.FAILED);
        assertThat(failedFinal.getLastSentAt()).isNull();
        assertThat(failedFinal.getLastDeliveryError()).contains("550");

        InvitationEmailOutbox failedOutbox = outboxRepository.findByInvitationIdOrderByCreatedAtDesc(failingInvId)
                .getFirst();
        assertThat(failedOutbox.getStatus()).isEqualTo(OutboxStatus.FAILED);
        assertThat(failedOutbox.getAttemptCount()).isEqualTo(3);
    }

    @Test
    void skipsSendingWhenRevokedUnpublishedEndedOrStoppedBeforeSend() {
        User admin = createAdmin("outbox-skip-admin@example.com");

        // 1. Revoked before send (even concurrently just before dispatch)
        UUID assessmentRevokeId = createAndPublishAssessment(admin.getId(), "Revoke Check Assessment");
        BatchInviteResponse revokeInvite = invitationService.inviteCandidates(
                assessmentRevokeId, List.of("revoked@example.com"), admin.getId());
        UUID revokedInvId = revokeInvite.invitations().getFirst().id();
        invitationService.revokeInvitation(assessmentRevokeId, revokedInvId, admin.getId());

        // 2. Unpublished before send (keeps invitation, clears pending outbox, marks failed)
        UUID assessmentUnpublishId = createAndPublishAssessment(admin.getId(), "Unpublish Check Assessment");
        BatchInviteResponse unpublishInvite = invitationService.inviteCandidates(
                assessmentUnpublishId, List.of("draft-later@example.com"), admin.getId());
        UUID unpublishInvId = unpublishInvite.invitations().getFirst().id();
        long publishedVersion = assessmentRepository.findById(assessmentUnpublishId).orElseThrow().getLockVersion();
        assessmentService.unpublishAssessment(assessmentUnpublishId, new AssessmentActionRequest(publishedVersion));

        // 3. Stopped before send (outbox recheck via InvitationAttemptLookup.isStopped)
        UUID assessmentStoppedId = createAndPublishAssessment(admin.getId(), "Stopped Check Assessment");
        BatchInviteResponse stoppedInvite = invitationService.inviteCandidates(
                assessmentStoppedId, List.of("stopped@example.com"), admin.getId());
        UUID stoppedInvId = stoppedInvite.invitations().getFirst().id();

        // 4. Ended before send (window closed after invitation was queued)
        UUID assessmentEndedId = createAndPublishAssessment(admin.getId(), "Ended Check Assessment");
        BatchInviteResponse endedInvite = invitationService.inviteCandidates(
                assessmentEndedId, List.of("ended@example.com"), admin.getId());
        UUID endedInvId = endedInvite.invitations().getFirst().id();
        jdbcTemplate.update(
                "UPDATE assessments SET starts_at = NOW() - INTERVAL '3 hours', ends_at = NOW() - INTERVAL '1 minute' WHERE id = ?",
                assessmentEndedId);

        EmailService fakeEmailService = mock(EmailService.class);
        InvitationAttemptLookup stopLookup = new InvitationAttemptLookup() {
            @Override
            public boolean hasAttempt(UUID assessmentId, String email) {
                return false;
            }

            @Override
            public boolean isStopped(UUID assessmentId) {
                return assessmentId.equals(assessmentStoppedId);
            }
        };

        InvitationOutboxWorker worker = newWorker(
                fakeEmailService, stopLookup, fastOutboxProperties(20, 0, 5), "skip-worker");
        while (worker.processNextBatch() > 0) {
            // drain
        }

        verify(fakeEmailService, never()).sendOnceStrict(anyString(), any(EmailTemplate.class));

        assertThat(invitationRepository.findById(revokedInvId).orElseThrow().getLastSentAt()).isNull();
        assertThat(outboxRepository.findByInvitationIdOrderByCreatedAtDesc(revokedInvId).getFirst().getStatus())
                .isEqualTo(OutboxStatus.SKIPPED);

        AssessmentInvitation unpubInv = invitationRepository.findById(unpublishInvId).orElseThrow();
        assertThat(unpubInv.getRevokedAt()).isNull();
        assertThat(unpubInv.getDeliveryStatus()).isEqualTo(InvitationDeliveryStatus.NOT_SENT);
        assertThat(unpubInv.getLastSentAt()).isNull();

        AssessmentInvitation stoppedInv = invitationRepository.findById(stoppedInvId).orElseThrow();
        assertThat(stoppedInv.getDeliveryStatus()).isEqualTo(InvitationDeliveryStatus.NOT_SENT);
        assertThat(stoppedInv.getLastSentAt()).isNull();
        assertThat(outboxRepository.findByInvitationIdOrderByCreatedAtDesc(stoppedInvId).getFirst().getStatus())
                .isEqualTo(OutboxStatus.SKIPPED);

        AssessmentInvitation endedInv = invitationRepository.findById(endedInvId).orElseThrow();
        assertThat(endedInv.getDeliveryStatus()).isEqualTo(InvitationDeliveryStatus.NOT_SENT);
        assertThat(endedInv.getLastSentAt()).isNull();
        assertThat(outboxRepository.findByInvitationIdOrderByCreatedAtDesc(endedInvId).getFirst().getStatus())
                .isEqualTo(OutboxStatus.SKIPPED);
    }

    @Test
    void respectsConfiguredRateLimitPerSecond() {
        User admin = createAdmin("outbox-rate-admin@example.com");
        UUID assessmentId = createAndPublishAssessment(admin.getId(), "Rate Pacing Assessment");
        invitationService.inviteCandidates(
                assessmentId,
                List.of("r1@example.com", "r2@example.com", "r3@example.com"),
                admin.getId());

        EmailService fakeEmailService = mock(EmailService.class);
        InvitationOutboxProperties props = fastOutboxProperties(10, 5, 3); // 5/sec -> 200ms between sends -> >=400ms for 3 emails
        InvitationOutboxWorker worker = newWorker(
                fakeEmailService, new NoOpInvitationAttemptLookup(), props, "paced-worker");

        long startNanos = System.nanoTime();
        int processed = 0;
        int n;
        while ((n = worker.processNextBatch()) > 0) {
            processed += n;
        }
        long elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000L;

        assertThat(processed).isEqualTo(3);
        assertThat(elapsedMillis).isGreaterThanOrEqualTo(320L);
    }

    @Test
    void slowSendRateCannotOutliveLeaseOrDoubleSendAcrossConcurrentWorkers() throws Exception {
        User admin = createAdmin("outbox-lease-admin@example.com");
        UUID assessmentId = createAndPublishAssessment(admin.getId(), "Slow Lease Renewal Assessment");

        List<String> emails = List.of(
                "slow1@example.com",
                "slow2@example.com",
                "slow3@example.com",
                "slow4@example.com",
                "slow5@example.com");
        invitationService.inviteCandidates(assessmentId, emails, admin.getId());

        Set<String> sentRecipients = ConcurrentHashMap.newKeySet();
        AtomicInteger totalCalls = new AtomicInteger();

        EmailService slowEmailService = mock(EmailService.class);
        doAnswer(invocation -> {
            String recipient = invocation.getArgument(0);
            // Simulate slow SMTP + slow rate so total duration (~1.3s) far exceeds leaseDuration (220ms)
            Thread.sleep(75);
            sentRecipients.add(recipient);
            totalCalls.incrementAndGet();
            return null;
        }).when(slowEmailService).sendOnceStrict(anyString(), any(EmailTemplate.class));

        InvitationOutboxProperties props = fastOutboxProperties(10, 5, 5); // 200ms interval + 75ms send
        props.setLeaseDuration(Duration.ofMillis(220));

        InvitationOutboxWorker worker1 = newWorker(
                slowEmailService, new NoOpInvitationAttemptLookup(), props, "slow-worker-1");
        InvitationOutboxWorker worker2 = newWorker(
                slowEmailService, new NoOpInvitationAttemptLookup(), props, "slow-worker-2");

        AtomicBoolean stopPolling = new AtomicBoolean(false);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<Integer> f2 = pool.submit(() -> {
                int count = 0;
                while (!stopPolling.get()) {
                    count += worker2.processNextBatch();
                    Thread.sleep(30);
                }
                count += worker2.processNextBatch();
                return count;
            });

            Future<Integer> f1 = pool.submit(() -> {
                int count = 0;
                int processed;
                while ((processed = worker1.processNextBatch()) > 0) {
                    count += processed;
                }
                return count;
            });

            int processed1 = f1.get();
            stopPolling.set(true);
            int processed2 = f2.get();
            assertThat(processed1 + processed2).isEqualTo(emails.size());
        }

        assertThat(totalCalls.get()).isEqualTo(emails.size());
        assertThat(sentRecipients).containsExactlyInAnyOrderElementsOf(emails);
        assertThat(invitationRepository.findAll()).allSatisfy(inv -> {
            assertThat(inv.getDeliveryStatus()).isEqualTo(InvitationDeliveryStatus.SENT);
            assertThat(inv.getLastSentAt()).isNotNull();
        });
    }

    private int runUntilDrained(InvitationOutboxWorker worker, CountDownLatch startLatch) throws InterruptedException {
        startLatch.await();
        int total = 0;
        while (true) {
            int processed = worker.processNextBatch();
            if (processed == 0) {
                break;
            }
            total += processed;
        }
        return total;
    }

    private InvitationOutboxWorker newWorker(
            EmailService emailService,
            InvitationAttemptLookup lookup,
            InvitationOutboxProperties properties,
            String workerId) {
        return new InvitationOutboxWorker(
                outboxRepository,
                lookup,
                emailService,
                actionLinkBuilder,
                properties,
                new TransactionTemplate(transactionManager),
                workerId);
    }

    private static InvitationOutboxProperties fastOutboxProperties(
            int batchSize, int maxPerSecond, int maxAttempts) {
        InvitationOutboxProperties props = new InvitationOutboxProperties();
        props.setEnabled(true);
        props.setBatchSize(batchSize);
        props.setMaxPerSecond(maxPerSecond);
        props.setMaxAttempts(maxAttempts);
        props.setInitialBackoff(Duration.ofMillis(10));
        props.setBackoffMultiplier(2.0);
        props.setMaxBackoff(Duration.ofMillis(100));
        props.setLeaseDuration(Duration.ofSeconds(5));
        return props;
    }

    private User createAdmin(String email) {
        User user = new User();
        user.setEmail(email);
        user.setFullName("Outbox Admin");
        user.setPasswordHash("hashed");
        user.setRole(Role.ADMIN);
        user.setEmailVerified(true);
        user.setEnabled(true);
        return userRepository.saveAndFlush(user);
    }

    private UUID createAndPublishAssessment(UUID adminId, String title) {
        Topic topic = new Topic();
        topic.setName(title + " Topic");
        topic.setSlug(UUID.randomUUID().toString());
        UUID topicId = topicRepository.saveAndFlush(topic).getId();

        Mcq mcq = new Mcq();
        mcq.setTopicId(topicId);
        mcq.setPromptMarkdown("Question prompt?");
        mcq.setDifficulty(McqDifficulty.EASY);
        mcq.setSelectionMode(McqSelectionMode.SINGLE);
        mcq.setStatus(McqStatus.PUBLISHED);
        McqOption o1 = new McqOption();
        o1.setOptionOrder(0);
        o1.setLabelMarkdown("Yes");
        o1.setCorrect(true);
        McqOption o2 = new McqOption();
        o2.setOptionOrder(1);
        o2.setLabelMarkdown("No");
        o2.setCorrect(false);
        mcq.replaceOptions(List.of(o1, o2));
        UUID mcqId = mcqRepository.saveAndFlush(mcq).getId();

        Instant now = Instant.now();
        var created = assessmentService.createAssessment(
                new CreateAssessmentRequest(
                        title,
                        "Description",
                        "Read carefully",
                        30,
                        now.minus(1, ChronoUnit.HOURS),
                        now.plus(4, ChronoUnit.HOURS)),
                adminId);
        var withQuestions = assessmentService.replaceQuestions(
                created.id(),
                new ReplaceAssessmentQuestionsRequest(
                        created.lockVersion(),
                        List.of(new AssessmentQuestionItemRequest(mcqId, BigDecimal.ONE, BigDecimal.ZERO))));
        return assessmentService.publishAssessment(
                withQuestions.id(),
                new AssessmentActionRequest(withQuestions.lockVersion())).id();
    }
}

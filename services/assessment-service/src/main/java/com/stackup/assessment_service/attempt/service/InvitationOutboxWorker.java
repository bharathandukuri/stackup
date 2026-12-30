package com.stackup.assessment_service.attempt.service;

import com.stackup.assessment_service.assessment.model.AssessmentStatus;
import com.stackup.assessment_service.attempt.repository.InvitationEmailOutboxRepository;
import com.stackup.assessment_service.attempt.repository.InvitationEmailOutboxRepositoryCustom.ClaimedOutboxItem;
import com.stackup.assessment_service.attempt.repository.InvitationEmailOutboxRepositoryCustom.OutboxSendContext;
import com.stackup.assessment_service.common.mail.config.InvitationOutboxProperties;
import com.stackup.assessment_service.common.mail.model.EmailTemplate;
import com.stackup.assessment_service.common.mail.service.EmailService;
import com.stackup.assessment_service.common.token.service.ActionLinkBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Processes {@code invitation_email_outbox} rows across one or more service instances using
 * {@code FOR UPDATE SKIP LOCKED}, bounded leases, configurable send pacing, and exponential backoff.
 */
@Service
public class InvitationOutboxWorker {

    private static final Logger log = LoggerFactory.getLogger(InvitationOutboxWorker.class);
    private static final int MAX_ERROR_LENGTH = 1000;
    private static final DateTimeFormatter UTC_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC);

    private final InvitationEmailOutboxRepository outboxRepository;
    private final InvitationAttemptLookup attemptLookup;
    private final EmailService emailService;
    private final ActionLinkBuilder actionLinkBuilder;
    private final InvitationOutboxProperties properties;
    private final TransactionTemplate transactionTemplate;
    private final String workerId;
    private long lastSendNanos = 0L;

    @Autowired
    public InvitationOutboxWorker(
            InvitationEmailOutboxRepository outboxRepository,
            InvitationAttemptLookup attemptLookup,
            EmailService emailService,
            ActionLinkBuilder actionLinkBuilder,
            InvitationOutboxProperties properties,
            PlatformTransactionManager transactionManager) {
        this(
                outboxRepository,
                attemptLookup,
                emailService,
                actionLinkBuilder,
                properties,
                new TransactionTemplate(transactionManager),
                "outbox-" + UUID.randomUUID());
    }

    public InvitationOutboxWorker(
            InvitationEmailOutboxRepository outboxRepository,
            InvitationAttemptLookup attemptLookup,
            EmailService emailService,
            ActionLinkBuilder actionLinkBuilder,
            InvitationOutboxProperties properties,
            TransactionTemplate transactionTemplate,
            String workerId) {
        this.outboxRepository = outboxRepository;
        this.attemptLookup = attemptLookup;
        this.emailService = emailService;
        this.actionLinkBuilder = actionLinkBuilder;
        this.properties = properties;
        this.transactionTemplate = transactionTemplate;
        this.workerId = workerId;
    }

    public String getWorkerId() {
        return workerId;
    }

    /**
     * Claims up to {@code batchSize} eligible outbox rows and processes each one outside the
     * claiming transaction so SMTP I/O never holds PostgreSQL row locks.
     *
     * @return number of claimed rows processed in this batch
     */
    public int processNextBatch() {
        if (!properties.isEnabled()) {
            return 0;
        }

        int batchSize = Math.max(1, properties.getBatchSize());
        Instant now = Instant.now();
        Instant leaseUntil = now.plus(properties.getLeaseDuration());

        List<ClaimedOutboxItem> claimed = transactionTemplate.execute(
                status -> outboxRepository.claimNextBatch(workerId, batchSize, now, leaseUntil));
        if (claimed == null || claimed.isEmpty()) {
            return 0;
        }

        for (ClaimedOutboxItem item : claimed) {
            processClaimedItem(item);
        }
        return claimed.size();
    }

    private void processClaimedItem(ClaimedOutboxItem item) {
        Optional<OutboxSendContext> maybeCtx = transactionTemplate.execute(
                status -> outboxRepository.findSendContext(item.id()));

        Instant checkTime = Instant.now();
        String skipReason = evaluateSkipReason(maybeCtx, checkTime);
        if (skipReason != null) {
            transactionTemplate.executeWithoutResult(status -> outboxRepository.markSkippedAndUpdateInvitationIfPending(
                    item.id(), workerId, item.invitationId(), skipReason, checkTime));
            return;
        }

        OutboxSendContext ctx = maybeCtx.get();
        paceBeforeSend();

        try {
            EmailTemplate template = new EmailTemplate.AssessmentInvitationEmail(
                    ctx.assessmentTitle(),
                    ctx.durationMinutes(),
                    formatScheduleSummary(ctx.startsAt(), ctx.endsAt()),
                    actionLinkBuilder.assessmentPreflightUrl(ctx.assessmentId()));
            emailService.sendOnceStrict(ctx.recipientEmail(), template);

            Instant sentAt = Instant.now();
            transactionTemplate.executeWithoutResult(status -> outboxRepository.markSentAndUpdateInvitation(
                    item.id(), workerId, item.invitationId(), sentAt));
        } catch (RuntimeException ex) {
            int nextAttemptCount = item.attemptCount() + 1;
            int maxAttempts = Math.max(1, item.maxAttempts());
            Instant failTime = Instant.now();
            String error = truncateError(ex);

            if (nextAttemptCount < maxAttempts) {
                Instant nextAttemptAt = failTime.plusMillis(computeBackoffMillis(nextAttemptCount));
                log.warn(
                        "Outbox send attempt {}/{} failed for invitation {} ({}); retrying at {}",
                        nextAttemptCount,
                        maxAttempts,
                        item.invitationId(),
                        error,
                        nextAttemptAt);
                transactionTemplate.executeWithoutResult(status -> outboxRepository.markRetryAndUpdateInvitation(
                        item.id(), workerId, item.invitationId(), nextAttemptCount, nextAttemptAt, error, failTime));
            } else {
                log.error(
                        "Outbox send permanently failed after {}/{} attempts for invitation {}: {}",
                        nextAttemptCount,
                        maxAttempts,
                        item.invitationId(),
                        error);
                transactionTemplate.executeWithoutResult(status -> outboxRepository.markFailedAndUpdateInvitation(
                        item.id(), workerId, item.invitationId(), nextAttemptCount, error, failTime));
            }
        }
    }

    private String evaluateSkipReason(Optional<OutboxSendContext> maybeCtx, Instant now) {
        if (maybeCtx == null || maybeCtx.isEmpty()) {
            return "Invitation or assessment no longer exists";
        }
        OutboxSendContext ctx = maybeCtx.get();
        if (ctx.invitationRevokedAt() != null) {
            return "Invitation revoked before send";
        }
        if (ctx.assessmentStatus() != AssessmentStatus.PUBLISHED) {
            return "Assessment is not published";
        }
        if (ctx.expectedPublishedAt() != null
                && !Objects.equals(ctx.expectedPublishedAt(), ctx.actualPublishedAt())) {
            return "Assessment was republished; resend required";
        }
        if (attemptLookup.isStopped(ctx.assessmentId())) {
            return "Assessment stopped before send";
        }
        if (ctx.endsAt() != null && !ctx.endsAt().isAfter(now)) {
            return "Assessment window ended before send";
        }
        return null;
    }

    private synchronized void paceBeforeSend() {
        int maxPerSecond = properties.getMaxPerSecond();
        if (maxPerSecond <= 0) {
            return;
        }
        long minIntervalNanos = Math.max(1L, 1_000_000_000L / maxPerSecond);
        long nowNanos = System.nanoTime();
        if (lastSendNanos > 0L) {
            long elapsedNanos = nowNanos - lastSendNanos;
            long remainingNanos = minIntervalNanos - elapsedNanos;
            if (remainingNanos > 0L) {
                long sleepMillis = remainingNanos / 1_000_000L;
                int sleepExtraNanos = (int) (remainingNanos % 1_000_000L);
                try {
                    Thread.sleep(sleepMillis, sleepExtraNanos);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            }
        }
        lastSendNanos = System.nanoTime();
    }

    private long computeBackoffMillis(int failedAttemptCount) {
        long initialMs = Math.max(0L, properties.getInitialBackoff().toMillis());
        long maxMs = Math.max(initialMs, properties.getMaxBackoff().toMillis());
        double multiplier = Math.max(1.0d, properties.getBackoffMultiplier());
        double raw = initialMs * Math.pow(multiplier, Math.max(0, failedAttemptCount - 1));
        if (Double.isNaN(raw) || Double.isInfinite(raw) || raw >= maxMs) {
            return maxMs;
        }
        return Math.max(0L, Math.round(raw));
    }

    private static String formatScheduleSummary(Instant startsAt, Instant endsAt) {
        if (startsAt != null && endsAt != null) {
            return UTC_FORMATTER.format(startsAt) + " to " + UTC_FORMATTER.format(endsAt);
        }
        if (endsAt != null) {
            return "Open until " + UTC_FORMATTER.format(endsAt);
        }
        return "Check assessment page for live window";
    }

    private static String truncateError(Throwable ex) {
        String msg = ex.getMessage();
        if (msg == null || msg.isBlank()) {
            msg = ex.getClass().getSimpleName();
        }
        return msg.length() <= MAX_ERROR_LENGTH ? msg : msg.substring(0, MAX_ERROR_LENGTH);
    }
}

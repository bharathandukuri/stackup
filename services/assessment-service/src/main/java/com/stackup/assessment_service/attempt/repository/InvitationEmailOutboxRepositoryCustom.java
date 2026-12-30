package com.stackup.assessment_service.attempt.repository;

import com.stackup.assessment_service.assessment.model.AssessmentStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InvitationEmailOutboxRepositoryCustom {

    List<ClaimedOutboxItem> claimNextBatch(
            String workerId,
            int batchSize,
            Instant now,
            Instant leaseUntil);

    Optional<OutboxSendContext> findSendContext(UUID outboxId);

    boolean markSentAndUpdateInvitation(
            UUID outboxId,
            String workerId,
            UUID invitationId,
            Instant sentAt);

    boolean markRetryAndUpdateInvitation(
            UUID outboxId,
            String workerId,
            UUID invitationId,
            int attemptCount,
            Instant nextAttemptAt,
            String error,
            Instant now);

    boolean markFailedAndUpdateInvitation(
            UUID outboxId,
            String workerId,
            UUID invitationId,
            int attemptCount,
            String error,
            Instant now);

    boolean markSkippedAndUpdateInvitationIfPending(
            UUID outboxId,
            String workerId,
            UUID invitationId,
            String reason,
            Instant now);

    int skipPendingByAssessmentId(UUID assessmentId, String reason, Instant now);

    int skipPendingByInvitationId(UUID invitationId, String reason, Instant now);

    record ClaimedOutboxItem(
            UUID id,
            UUID invitationId,
            UUID assessmentId,
            String recipientEmail,
            Instant assessmentPublishedAt,
            int attemptCount,
            int maxAttempts) {
    }

    record OutboxSendContext(
            UUID outboxId,
            UUID invitationId,
            UUID assessmentId,
            String recipientEmail,
            Instant expectedPublishedAt,
            Instant invitationRevokedAt,
            AssessmentStatus assessmentStatus,
            String assessmentTitle,
            int durationMinutes,
            Instant startsAt,
            Instant endsAt,
            Instant actualPublishedAt) {
    }
}

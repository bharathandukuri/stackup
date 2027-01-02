package com.stackup.assessment_service.attempt.repository;

import com.stackup.assessment_service.assessment.model.AssessmentStatus;
import com.stackup.assessment_service.assessment.model.ResultReleasePolicy;
import com.stackup.assessment_service.attempt.model.InvitationDeliveryStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AssessmentInvitationRepositoryCustom {

    Page<AssessmentInvitationRow> findInvitationPage(
            UUID assessmentId,
            InvitationFilter filter,
            Pageable pageable);

    InvitationSummaryCounts countSummaryByAssessmentId(UUID assessmentId);

    Page<CandidateInvitationRow> findCandidateInvitationsPage(
            String normalizedEmail,
            Pageable pageable);

    Optional<CandidatePreflightRow> findCandidatePreflight(
            UUID assessmentId,
            String normalizedEmail);

    int markPendingInvitationsNotSentOnUnpublish(
            UUID assessmentId,
            String reason,
            Instant now);

    List<UnsentInvitationTarget> findUnsentActiveInvitationsWithoutActiveOutbox(UUID assessmentId);

    int markInvitationsPendingForResend(
            UUID assessmentId,
            List<UUID> invitationIds,
            Instant now);

    enum InvitationActiveFilter {
        ALL,
        ACTIVE,
        REVOKED
    }

    record InvitationFilter(
            InvitationActiveFilter status,
            InvitationDeliveryStatus deliveryStatus,
            String search) {
    }

    record AssessmentInvitationRow(
            UUID id,
            UUID assessmentId,
            String email,
            UUID userId,
            String userFullName,
            Boolean userEmailVerified,
            InvitationDeliveryStatus deliveryStatus,
            String lastDeliveryError,
            Instant invitedAt,
            Instant lastSentAt,
            Instant revokedAt) {
    }

    record InvitationSummaryCounts(
            long activeCount,
            long revokedCount,
            long pendingCount,
            long sentCount,
            long failedCount,
            long notSentCount) {
    }

    record UnsentInvitationTarget(
            UUID id,
            String email) {
    }

    record CandidateInvitationRow(
            UUID assessmentId,
            String title,
            String description,
            int durationMinutes,
            Instant startsAt,
            Instant endsAt,
            Instant invitedAt,
            ResultReleasePolicy resultReleasePolicy,
            Instant resultsReleaseAt,
            Instant resultsReleasedAt,
            Instant stoppedAt) {
    }

    record CandidatePreflightRow(
            UUID assessmentId,
            String title,
            String description,
            String instructionsMarkdown,
            AssessmentStatus assessmentStatus,
            int durationMinutes,
            Instant startsAt,
            Instant endsAt,
            int questionCount,
            BigDecimal totalMarks) {
    }
}

package com.stackup.assessment_service.attempt.repository;

import com.stackup.assessment_service.attempt.dto.AdminAttemptFilterStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface AttemptRepositoryCustom {

    List<UUID> findExpiredInProgressIds(Instant graceCutoff, int limit);

    Page<AdminAttemptSummaryRow> findAdminAttemptsPage(
            UUID assessmentId,
            AdminAttemptFilterStatus status,
            String search,
            Pageable pageable);

    List<AdminAttemptSummaryRow> findAdminAttemptsForExport(
            UUID assessmentId,
            AdminAttemptFilterStatus status,
            String search);

    AdminAttemptCounts findAdminAttemptCounts(UUID assessmentId);

    record AdminAttemptSummaryRow(
            UUID attemptId,
            UUID assessmentId,
            UUID userId,
            String candidateEmail,
            String candidateName,
            Integer attemptNumber,
            AdminAttemptFilterStatus status,
            Instant startedAt,
            Instant deadlineAt,
            Instant submittedAt,
            Instant finalizedAt,
            Instant terminatedAt,
            UUID terminatedBy,
            String terminationReason,
            Instant resetAt,
            UUID resetBy,
            BigDecimal score,
            BigDecimal maxScore) {
    }

    record AdminAttemptCounts(
            long notStartedCount,
            long inProgressCount,
            long submittedCount,
            long expiredCount,
            long stoppedCount,
            long terminatedCount,
            long resetCount) {
    }
}

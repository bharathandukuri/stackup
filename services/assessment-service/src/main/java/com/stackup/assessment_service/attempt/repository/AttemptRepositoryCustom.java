package com.stackup.assessment_service.attempt.repository;

import com.stackup.assessment_service.attempt.model.AttemptStatus;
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
            AttemptStatus status,
            String search,
            Pageable pageable);

    record AdminAttemptSummaryRow(
            UUID attemptId,
            UUID assessmentId,
            UUID userId,
            String candidateEmail,
            int attemptNumber,
            AttemptStatus status,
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
}

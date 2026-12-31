package com.stackup.assessment_service.attempt.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record AdminAttemptSummaryResponse(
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
        BigDecimal maxScore
) {
}

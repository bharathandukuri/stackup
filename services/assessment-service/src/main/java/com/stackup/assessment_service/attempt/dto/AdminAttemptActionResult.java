package com.stackup.assessment_service.attempt.dto;

import com.stackup.assessment_service.attempt.model.AttemptStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record AdminAttemptActionResult(
        UUID attemptId,
        UUID assessmentId,
        UUID userId,
        AttemptStatus status,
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

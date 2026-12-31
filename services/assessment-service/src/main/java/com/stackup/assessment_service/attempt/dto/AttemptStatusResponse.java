package com.stackup.assessment_service.attempt.dto;

import com.stackup.assessment_service.attempt.model.AttemptStatus;

import java.time.Instant;
import java.util.UUID;

public record AttemptStatusResponse(
        UUID attemptId,
        UUID assessmentId,
        String title,
        int durationMinutes,
        AttemptStatus status,
        Instant startedAt,
        Instant deadlineAt,
        Instant serverTime,
        Instant submittedAt,
        Instant finalizedAt,
        Instant resultReleaseAt,
        boolean resultsReleased
) {
}

package com.stackup.assessment_service.attempt.dto;

import java.time.Instant;
import java.util.UUID;

public record StopAssessmentResult(
        UUID assessmentId,
        Instant stoppedAt,
        int stoppedAttemptCount,
        long lockVersion
) {
}

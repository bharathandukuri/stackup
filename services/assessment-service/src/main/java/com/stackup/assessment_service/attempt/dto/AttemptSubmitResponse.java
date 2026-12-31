package com.stackup.assessment_service.attempt.dto;

import com.stackup.assessment_service.attempt.model.AttemptStatus;

import java.time.Instant;
import java.util.UUID;

public record AttemptSubmitResponse(
        UUID attemptId,
        AttemptStatus status,
        Instant submittedAt,
        Instant finalizedAt) {
}

package com.stackup.assessment_service.attempt.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record StartAttemptRequest(
        @NotNull(message = "assessmentId is required")
        UUID assessmentId
) {
}

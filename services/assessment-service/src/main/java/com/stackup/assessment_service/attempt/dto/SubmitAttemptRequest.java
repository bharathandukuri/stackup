package com.stackup.assessment_service.attempt.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record SubmitAttemptRequest(
        @NotNull(message = "sessionId is required")
        UUID sessionId
) {
}

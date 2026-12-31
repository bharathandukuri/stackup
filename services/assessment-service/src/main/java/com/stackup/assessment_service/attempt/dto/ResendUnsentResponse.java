package com.stackup.assessment_service.attempt.dto;

public record ResendUnsentResponse(
        int queuedCount,
        int alreadyPendingCount) {
}

package com.stackup.assessment_service.assessment.dto;

import jakarta.validation.constraints.NotNull;

public record AssessmentActionRequest(
        @NotNull(message = "Lock version is required")
        Long lockVersion) {
}

package com.stackup.assessment_service.assessment.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record ReplaceAssessmentQuestionsRequest(
        @NotNull(message = "Lock version is required")
        Long lockVersion,
        @NotNull(message = "Questions list is required")
        @Valid
        List<AssessmentQuestionItemRequest> questions) {
}

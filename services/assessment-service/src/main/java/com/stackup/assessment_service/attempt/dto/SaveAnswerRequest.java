package com.stackup.assessment_service.attempt.dto;

import com.stackup.assessment_service.attempt.model.QuestionType;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import tools.jackson.databind.JsonNode;

import java.util.UUID;

public record SaveAnswerRequest(
        @NotNull(message = "sessionId is required")
        UUID sessionId,
        @Min(value = 0, message = "clientSeq must be non-negative")
        long clientSeq,
        @NotNull(message = "questionType is required")
        QuestionType questionType,
        @NotNull(message = "answerPayload is required")
        JsonNode answerPayload
) {
}

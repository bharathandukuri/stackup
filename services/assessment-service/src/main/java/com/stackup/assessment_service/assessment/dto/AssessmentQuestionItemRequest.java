package com.stackup.assessment_service.assessment.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.UUID;

public record AssessmentQuestionItemRequest(
        @NotNull(message = "MCQ id is required")
        UUID mcqId,
        @DecimalMin(value = "0.01", message = "Marks must be greater than zero")
        @Digits(integer = 6, fraction = 2, message = "Marks must have at most 6 integer digits and 2 decimal places")
        BigDecimal marks,
        @DecimalMin(value = "0.00", message = "Negative marks cannot be negative")
        @Digits(integer = 6, fraction = 2, message = "Negative marks must have at most 6 integer digits and 2 decimal places")
        BigDecimal negativeMarks) {
}

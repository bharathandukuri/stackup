package com.stackup.assessment_service.assessment.dto;

import com.stackup.assessment_service.assessment.model.ResultReleasePolicy;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public record UpdateAssessmentRequest(
        @NotBlank(message = "Title is required")
        @Size(max = 200, message = "Title must not exceed 200 characters")
        String title,
        @Size(max = 5000, message = "Description must not exceed 5000 characters")
        String description,
        @Size(max = 50000, message = "Instructions must not exceed 50000 characters")
        String instructionsMarkdown,
        @NotNull(message = "Duration is required")
        @Min(value = 1, message = "Duration must be at least 1 minute")
        Integer durationMinutes,
        Instant startsAt,
        Instant endsAt,
        ResultReleasePolicy resultReleasePolicy,
        Instant resultsReleaseAt,
        @NotNull(message = "Lock version is required")
        Long lockVersion) {

    public UpdateAssessmentRequest(
            String title,
            String description,
            String instructionsMarkdown,
            Integer durationMinutes,
            Instant startsAt,
            Instant endsAt,
            Long lockVersion) {
        this(title, description, instructionsMarkdown, durationMinutes, startsAt, endsAt, null, null, lockVersion);
    }
}

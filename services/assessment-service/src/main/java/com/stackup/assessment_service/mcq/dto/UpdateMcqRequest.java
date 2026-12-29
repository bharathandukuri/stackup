package com.stackup.assessment_service.mcq.dto;

import com.stackup.assessment_service.mcq.model.McqDifficulty;
import com.stackup.assessment_service.mcq.model.McqSelectionMode;
import com.stackup.assessment_service.mcq.model.McqStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public record UpdateMcqRequest(
        @NotNull(message = "Topic is required")
        UUID topicId,

        @NotBlank(message = "Question prompt is required")
        String promptMarkdown,

        String explanationMarkdown,

        @NotNull(message = "Options are required")
        @Size(min = 2, max = 6, message = "An MCQ must have between 2 and 6 options")
        @Valid
        List<McqOptionRequest> options,

        @NotNull(message = "Difficulty is required")
        McqDifficulty difficulty,

        @NotNull(message = "Selection mode is required")
        McqSelectionMode selectionMode,

        @NotNull(message = "Status is required")
        McqStatus status,

        Map<String, String> mediaManifest,

        @NotNull(message = "Lock version is required")
        Long lockVersion
) {
}

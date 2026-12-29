package com.stackup.assessment_service.mcq.dto;

import com.stackup.assessment_service.mcq.model.McqDifficulty;
import com.stackup.assessment_service.mcq.model.McqSelectionMode;
import com.stackup.assessment_service.mcq.model.McqStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record McqSummaryResponse(
        UUID id,
        UUID topicId,
        String topicName,
        String promptMarkdown,
        McqDifficulty difficulty,
        McqSelectionMode selectionMode,
        McqStatus status,
        int optionCount,
        long lockVersion,
        boolean usedInPublishedAssessment,
        Instant createdAt,
        Instant updatedAt
) {
}

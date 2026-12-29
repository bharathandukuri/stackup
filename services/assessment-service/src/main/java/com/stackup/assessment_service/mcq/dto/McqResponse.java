package com.stackup.assessment_service.mcq.dto;

import com.stackup.assessment_service.mcq.model.McqDifficulty;
import com.stackup.assessment_service.mcq.model.McqSelectionMode;
import com.stackup.assessment_service.mcq.model.McqStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record McqResponse(
        UUID id,
        UUID topicId,
        String topicName,
        UUID parentTopicId,
        String promptMarkdown,
        String explanationMarkdown,
        McqDifficulty difficulty,
        McqSelectionMode selectionMode,
        McqStatus status,
        List<McqOptionResponse> options,
        long lockVersion,
        boolean usedInPublishedAssessment,
        UUID createdBy,
        Instant createdAt,
        Instant updatedAt
) {
}

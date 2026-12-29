package com.stackup.assessment_service.mcq.repository;

import com.stackup.assessment_service.mcq.model.McqDifficulty;
import com.stackup.assessment_service.mcq.model.McqSelectionMode;
import com.stackup.assessment_service.mcq.model.McqStatus;

import java.time.Instant;
import java.util.UUID;

public record McqSummaryRow(
        UUID id,
        UUID topicId,
        String topicName,
        String promptMarkdown,
        McqDifficulty difficulty,
        McqSelectionMode selectionMode,
        McqStatus status,
        int optionCount,
        long lockVersion,
        Instant createdAt,
        Instant updatedAt
) {
}

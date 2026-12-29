package com.stackup.assessment_service.mcq.repository;

import com.stackup.assessment_service.mcq.model.McqDifficulty;
import com.stackup.assessment_service.mcq.model.McqStatus;

import java.util.List;
import java.util.UUID;

public record McqFilter(
        List<UUID> topicIds,
        McqDifficulty difficulty,
        McqStatus status,
        String search
) {
}

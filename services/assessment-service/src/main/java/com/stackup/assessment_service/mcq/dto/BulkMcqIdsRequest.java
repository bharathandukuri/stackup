package com.stackup.assessment_service.mcq.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

public record BulkMcqIdsRequest(
        @NotEmpty(message = "At least one MCQ id is required")
        List<@NotNull UUID> ids
) {
}

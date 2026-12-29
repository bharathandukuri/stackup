package com.stackup.assessment_service.mcq.dto;

import com.stackup.assessment_service.mcq.model.McqStatus;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

public record BulkMcqStatusRequest(
        @NotEmpty(message = "At least one MCQ id is required")
        List<@NotNull UUID> ids,

        @NotNull(message = "Status is required")
        McqStatus status
) {
}

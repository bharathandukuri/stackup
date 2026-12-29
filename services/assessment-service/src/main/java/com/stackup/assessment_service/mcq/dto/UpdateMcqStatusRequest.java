package com.stackup.assessment_service.mcq.dto;

import com.stackup.assessment_service.mcq.model.McqStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateMcqStatusRequest(
        @NotNull(message = "Status is required")
        McqStatus status,

        @NotNull(message = "Lock version is required")
        Long lockVersion
) {
}

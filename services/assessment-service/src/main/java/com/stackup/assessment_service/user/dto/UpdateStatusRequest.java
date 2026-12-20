package com.stackup.assessment_service.user.dto;

import jakarta.validation.constraints.NotNull;

public record UpdateStatusRequest(
        @NotNull(message = "Enabled status is required")
        Boolean enabled
) {}

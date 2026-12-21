package com.stackup.assessment_service.user.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public record BulkUserStatusRequest(
        @NotEmpty(message = "At least one user ID is required")
        @Size(max = 100, message = "At most 100 users can be updated at once")
        List<@NotNull(message = "User ID must not be null") UUID> ids,

        @NotNull(message = "Enabled status is required")
        Boolean enabled
) {
}

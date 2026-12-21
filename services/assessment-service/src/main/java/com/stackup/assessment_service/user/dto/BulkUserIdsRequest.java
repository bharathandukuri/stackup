package com.stackup.assessment_service.user.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public record BulkUserIdsRequest(
        @NotEmpty(message = "At least one user ID is required")
        @Size(max = 100, message = "At most 100 users can be processed at once")
        List<@NotNull(message = "User ID must not be null") UUID> ids
) {
}

package com.stackup.assessment_service.user.dto;

import com.stackup.assessment_service.user.model.Role;
import jakarta.validation.constraints.NotNull;

public record UpdateRoleRequest(
        @NotNull(message = "Role is required")
        Role role
) {}

package com.stackup.assessment_service.user.dto;

import com.stackup.assessment_service.user.model.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateUserRequest(
        @NotBlank(message = "Email is required")
        @Email(message = "Email must be valid")
        @Size(max = 255, message = "Email must be at most 255 characters")
        String email,

        @NotBlank(message = "Password is required")
        @Size(min = 8, max = 72, message = "Password must be between 8 and 72 characters")
        String password,

        @NotBlank(message = "Full name is required")
        @Size(min = 1, max = 120, message = "Full name must be between 1 and 120 characters")
        String fullName,

        @NotNull(message = "Role is required")
        Role role,

        @NotNull(message = "Email verified status is required")
        Boolean emailVerified,

        @NotNull(message = "Password rotation requirement is required")
        Boolean mustChangePassword
) {}

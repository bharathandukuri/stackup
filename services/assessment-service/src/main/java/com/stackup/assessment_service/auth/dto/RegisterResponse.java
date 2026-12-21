package com.stackup.assessment_service.auth.dto;

import com.stackup.assessment_service.user.dto.UserResponse;

public record RegisterResponse(
        String message,
        UserResponse user
) {
}

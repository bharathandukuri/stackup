package com.stackup.assessment_service.auth.dto;

import com.stackup.assessment_service.user.dto.UserResponse;

public record AuthResponse(
        String accessToken,
        String tokenType,
        long expiresIn,
        UserResponse user
) {}

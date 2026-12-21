package com.stackup.assessment_service.user.dto;

public record UserStatsResponse(
        long total,
        long active,
        long disabled,
        long verified,
        long pending,
        long admins,
        long creators,
        long candidates
) {
}

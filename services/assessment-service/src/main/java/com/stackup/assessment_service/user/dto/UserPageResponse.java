package com.stackup.assessment_service.user.dto;

import java.util.List;

public record UserPageResponse(
        List<UserResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean first,
        boolean last,
        UserStatsResponse stats
) {
}

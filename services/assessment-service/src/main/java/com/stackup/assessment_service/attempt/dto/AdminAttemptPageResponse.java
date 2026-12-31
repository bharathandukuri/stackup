package com.stackup.assessment_service.attempt.dto;

import java.util.List;

public record AdminAttemptPageResponse(
        List<AdminAttemptSummaryResponse> items,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean hasNext,
        boolean hasPrevious,
        long notStartedCount,
        long inProgressCount,
        long submittedCount,
        long expiredCount,
        long stoppedCount,
        long terminatedCount,
        long resetCount
) {
}

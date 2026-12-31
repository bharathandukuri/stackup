package com.stackup.assessment_service.attempt.dto;

import java.util.List;

public record AssessmentInvitationPageResponse(
        List<AssessmentInvitationResponse> items,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean hasNext,
        boolean hasPrevious,
        long activeCount,
        long revokedCount,
        long pendingCount,
        long sentCount,
        long failedCount,
        long notSentCount) {
}

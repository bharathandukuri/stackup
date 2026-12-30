package com.stackup.assessment_service.assessment.dto;

import java.util.List;

public record AssessmentPageResponse(
        List<AssessmentSummaryResponse> items,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean hasNext,
        boolean hasPrevious) {
}

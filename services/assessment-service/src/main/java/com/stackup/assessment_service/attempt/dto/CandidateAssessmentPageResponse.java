package com.stackup.assessment_service.attempt.dto;

import java.util.List;

public record CandidateAssessmentPageResponse(
        List<CandidateAssessmentSummaryResponse> items,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean hasNext,
        boolean hasPrevious) {
}

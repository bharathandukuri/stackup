package com.stackup.assessment_service.mcq.dto;

import java.util.List;

public record McqPageResponse(
        List<McqSummaryResponse> items,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean hasNext,
        boolean hasPrevious
) {
}

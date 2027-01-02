package com.stackup.assessment_service.assessment.dto;

import com.stackup.assessment_service.assessment.model.AssessmentStatus;
import com.stackup.assessment_service.assessment.model.AssessmentWindowState;
import com.stackup.assessment_service.assessment.model.ResultReleasePolicy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record AssessmentSummaryResponse(
        UUID id,
        String title,
        AssessmentStatus status,
        AssessmentWindowState windowState,
        int durationMinutes,
        Instant startsAt,
        Instant endsAt,
        Instant publishedAt,
        Instant archivedAt,
        ResultReleasePolicy resultReleasePolicy,
        Instant resultsReleaseAt,
        Instant resultsReleasedAt,
        int questionCount,
        BigDecimal totalMarks,
        long lockVersion,
        Instant createdAt,
        Instant updatedAt) {
}

package com.stackup.assessment_service.assessment.repository;

import com.stackup.assessment_service.assessment.model.AssessmentStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record AssessmentSummaryRow(
        UUID id,
        String title,
        AssessmentStatus status,
        int durationMinutes,
        Instant startsAt,
        Instant endsAt,
        Instant publishedAt,
        Instant archivedAt,
        int questionCount,
        BigDecimal totalMarks,
        long lockVersion,
        Instant createdAt,
        Instant updatedAt) {
}

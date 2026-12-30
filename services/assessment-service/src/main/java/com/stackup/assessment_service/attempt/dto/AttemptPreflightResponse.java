package com.stackup.assessment_service.attempt.dto;

import com.stackup.assessment_service.assessment.model.AssessmentWindowState;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record AttemptPreflightResponse(
        UUID assessmentId,
        String title,
        String description,
        String instructionsMarkdown,
        int durationMinutes,
        Instant startsAt,
        Instant endsAt,
        AssessmentWindowState windowState,
        int questionCount,
        BigDecimal totalMarks,
        UUID attemptId,
        String attemptStatus,
        boolean canStart,
        boolean canResume) {
}

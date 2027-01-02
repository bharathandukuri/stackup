package com.stackup.assessment_service.attempt.dto;

import com.stackup.assessment_service.assessment.model.AssessmentWindowState;

import java.time.Instant;
import java.util.UUID;

public record CandidateAssessmentSummaryResponse(
        UUID assessmentId,
        String title,
        String description,
        int durationMinutes,
        Instant startsAt,
        Instant endsAt,
        AssessmentWindowState windowState,
        Instant invitedAt,
        UUID attemptId,
        String attemptStatus,
        boolean canStart,
        boolean canResume,
        Instant resultReleaseAt,
        boolean resultsReleased) {
}

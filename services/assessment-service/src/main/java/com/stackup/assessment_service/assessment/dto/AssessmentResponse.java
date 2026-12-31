package com.stackup.assessment_service.assessment.dto;

import com.stackup.assessment_service.assessment.model.AssessmentStatus;
import com.stackup.assessment_service.assessment.model.AssessmentWindowState;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record AssessmentResponse(
        UUID id,
        String title,
        String description,
        String instructionsMarkdown,
        AssessmentStatus status,
        AssessmentWindowState windowState,
        int durationMinutes,
        Instant startsAt,
        Instant endsAt,
        Instant publishedAt,
        Instant archivedAt,
        Instant stoppedAt,
        long lockVersion,
        boolean hasUnpublishedQuestions,
        long activeInvitationCount,
        BigDecimal totalMarks,
        List<AssessmentQuestionResponse> questions,
        UUID createdBy,
        Instant createdAt,
        Instant updatedAt) {
}

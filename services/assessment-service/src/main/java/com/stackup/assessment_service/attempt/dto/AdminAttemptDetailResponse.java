package com.stackup.assessment_service.attempt.dto;

import com.stackup.assessment_service.attempt.dto.AttemptReviewResponse.ReviewQuestionItem;
import com.stackup.assessment_service.attempt.model.AttemptStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record AdminAttemptDetailResponse(
        UUID attemptId,
        UUID assessmentId,
        UUID userId,
        String candidateEmail,
        String candidateName,
        int attemptNumber,
        AttemptStatus status,
        Instant startedAt,
        Instant deadlineAt,
        Instant submittedAt,
        Instant finalizedAt,
        Instant terminatedAt,
        UUID terminatedBy,
        String terminationReason,
        Instant resetAt,
        UUID resetBy,
        BigDecimal score,
        BigDecimal maxScore,
        List<ReviewQuestionItem> questions
) {
}

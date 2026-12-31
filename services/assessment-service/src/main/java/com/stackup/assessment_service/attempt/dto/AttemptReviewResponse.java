package com.stackup.assessment_service.attempt.dto;

import com.stackup.assessment_service.attempt.model.AnswerGradingStatus;
import com.stackup.assessment_service.attempt.model.AttemptStatus;
import com.stackup.assessment_service.attempt.model.QuestionType;
import com.stackup.assessment_service.mcq.model.McqDifficulty;
import com.stackup.assessment_service.mcq.model.McqSelectionMode;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record AttemptReviewResponse(
        UUID attemptId,
        UUID assessmentId,
        String title,
        AttemptStatus status,
        Instant startedAt,
        Instant deadlineAt,
        Instant submittedAt,
        Instant finalizedAt,
        Instant resultReleaseAt,
        BigDecimal score,
        BigDecimal maxScore,
        List<ReviewQuestionItem> questions
) {

    public record ReviewQuestionItem(
            UUID questionSnapshotId,
            int questionOrder,
            QuestionType questionType,
            BigDecimal marks,
            BigDecimal negativeMarks,
            String promptMarkdown,
            McqDifficulty difficulty,
            McqSelectionMode selectionMode,
            String explanationMarkdown,
            List<ReviewOptionItem> options,
            JsonNode candidateAnswer,
            AnswerGradingStatus gradingStatus,
            BigDecimal marksAwarded
    ) {
    }

    public record ReviewOptionItem(
            UUID optionSnapshotId,
            int optionOrder,
            String labelMarkdown,
            boolean correct
    ) {
    }
}

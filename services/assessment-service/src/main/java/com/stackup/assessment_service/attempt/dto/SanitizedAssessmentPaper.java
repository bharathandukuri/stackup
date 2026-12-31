package com.stackup.assessment_service.attempt.dto;

import com.stackup.assessment_service.attempt.model.QuestionType;
import com.stackup.assessment_service.mcq.model.McqDifficulty;
import com.stackup.assessment_service.mcq.model.McqSelectionMode;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Candidate-safe frozen paper cached in Redis by {@code (assessmentId, publishedAt)}.
 * Must never expose option correctness flags or question explanations.
 */
public record SanitizedAssessmentPaper(
        UUID assessmentId,
        Instant publishedAt,
        List<SanitizedQuestion> questions) {

    public record SanitizedQuestion(
            UUID questionSnapshotId,
            int questionOrder,
            QuestionType questionType,
            BigDecimal marks,
            BigDecimal negativeMarks,
            String promptMarkdown,
            McqDifficulty difficulty,
            McqSelectionMode selectionMode,
            List<SanitizedOption> options) {
    }

    public record SanitizedOption(
            UUID optionSnapshotId,
            int optionOrder,
            String labelMarkdown) {
    }
}

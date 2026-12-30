package com.stackup.assessment_service.assessment.repository;

import com.stackup.assessment_service.mcq.model.McqDifficulty;
import com.stackup.assessment_service.mcq.model.McqSelectionMode;
import com.stackup.assessment_service.mcq.model.McqStatus;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record AssessmentDraftQuestionRow(
        UUID questionId,
        UUID mcqId,
        UUID topicId,
        String topicName,
        int questionOrder,
        BigDecimal marks,
        BigDecimal negativeMarks,
        String promptMarkdown,
        String explanationMarkdown,
        McqDifficulty difficulty,
        McqSelectionMode selectionMode,
        McqStatus mcqStatus,
        List<DraftOptionRow> options) {

    public record DraftOptionRow(
            UUID id,
            int optionOrder,
            String labelMarkdown,
            boolean correct) {
    }
}

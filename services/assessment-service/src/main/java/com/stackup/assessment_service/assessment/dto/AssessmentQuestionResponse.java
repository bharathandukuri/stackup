package com.stackup.assessment_service.assessment.dto;

import com.stackup.assessment_service.mcq.model.McqDifficulty;
import com.stackup.assessment_service.mcq.model.McqSelectionMode;
import com.stackup.assessment_service.mcq.model.McqStatus;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record AssessmentQuestionResponse(
        UUID id,
        UUID sourceMcqId,
        int questionOrder,
        BigDecimal marks,
        BigDecimal negativeMarks,
        String promptMarkdown,
        String explanationMarkdown,
        McqDifficulty difficulty,
        McqSelectionMode selectionMode,
        McqStatus sourceMcqStatus,
        boolean unpublishedWarning,
        List<AssessmentOptionResponse> options) {
}

package com.stackup.assessment_service.attempt.service;

import com.stackup.assessment_service.attempt.model.AnswerGradingStatus;

import java.math.BigDecimal;

public record QuestionScoreResult(
        AnswerGradingStatus gradingStatus,
        BigDecimal marksAwarded) {
}

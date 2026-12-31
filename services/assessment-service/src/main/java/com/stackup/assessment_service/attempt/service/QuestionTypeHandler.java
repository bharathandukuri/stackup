package com.stackup.assessment_service.attempt.service;

import com.stackup.assessment_service.assessment.model.AssessmentQuestionSnapshot;
import com.stackup.assessment_service.attempt.model.AttemptAnswer;
import com.stackup.assessment_service.attempt.model.QuestionType;
import tools.jackson.databind.JsonNode;

public interface QuestionTypeHandler {

    QuestionType supportedType();

    /**
     * Validates candidate answer payload against the frozen question snapshot and returns a
     * canonical JSON string for persistence in {@code attempt_answers.answer_payload}.
     */
    String validateAndNormalizeAnswer(AssessmentQuestionSnapshot snapshot, JsonNode rawPayload);

    /**
     * Scores a single snapshot question using the persisted answer (or {@code null} if never answered).
     */
    QuestionScoreResult score(AssessmentQuestionSnapshot snapshot, AttemptAnswer answer);
}

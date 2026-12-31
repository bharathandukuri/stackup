package com.stackup.assessment_service.attempt.service;

import com.stackup.assessment_service.assessment.model.AssessmentOptionSnapshot;
import com.stackup.assessment_service.assessment.model.AssessmentQuestionSnapshot;
import com.stackup.assessment_service.attempt.model.AnswerGradingStatus;
import com.stackup.assessment_service.attempt.model.AttemptAnswer;
import com.stackup.assessment_service.attempt.model.QuestionType;
import com.stackup.assessment_service.mcq.model.McqSelectionMode;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Component
public class McqQuestionTypeHandler implements QuestionTypeHandler {

    private static final BigDecimal ZERO_SCORE = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    private final ObjectMapper objectMapper;

    public McqQuestionTypeHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public QuestionType supportedType() {
        return QuestionType.MCQ;
    }

    @Override
    public String validateAndNormalizeAnswer(AssessmentQuestionSnapshot snapshot, JsonNode rawPayload) {
        if (rawPayload == null || !rawPayload.isObject()) {
            throw new IllegalArgumentException("Answer payload must be a JSON object");
        }
        JsonNode selectedNode = rawPayload.get("selectedOptionIds");
        if (selectedNode == null || !selectedNode.isArray()) {
            throw new IllegalArgumentException("selectedOptionIds must be an array");
        }

        Set<UUID> validOptionIds = snapshot.getOptions().stream()
                .map(AssessmentOptionSnapshot::getId)
                .collect(java.util.stream.Collectors.toSet());

        Set<UUID> seen = new LinkedHashSet<>();
        List<UUID> normalized = new ArrayList<>(selectedNode.size());
        for (JsonNode element : selectedNode) {
            if (element == null || !element.isString()) {
                throw new IllegalArgumentException("Each selectedOptionIds entry must be a UUID string");
            }
            UUID optionId;
            try {
                optionId = UUID.fromString(element.asString());
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException("Invalid option ID: " + element.asString(), ex);
            }
            if (!seen.add(optionId)) {
                throw new IllegalArgumentException("Duplicate option IDs are not allowed: " + optionId);
            }
            if (!validOptionIds.contains(optionId)) {
                throw new IllegalArgumentException("Option does not belong to this question: " + optionId);
            }
            normalized.add(optionId);
        }

        if (snapshot.getSelectionMode() == McqSelectionMode.SINGLE && normalized.size() > 1) {
            throw new IllegalArgumentException("Single-choice questions allow at most one selected option");
        }

        return objectMapper.writeValueAsString(new McqAnswerPayload(normalized));
    }

    @Override
    public QuestionScoreResult score(AssessmentQuestionSnapshot snapshot, AttemptAnswer answer) {
        if (answer == null || answer.getAnswerPayload() == null || answer.getAnswerPayload().isBlank()) {
            return new QuestionScoreResult(AnswerGradingStatus.GRADED, ZERO_SCORE);
        }

        McqAnswerPayload parsed = objectMapper.readValue(answer.getAnswerPayload(), McqAnswerPayload.class);
        List<UUID> selectedList = parsed.selectedOptionIds();
        if (selectedList == null || selectedList.isEmpty()) {
            return new QuestionScoreResult(AnswerGradingStatus.GRADED, ZERO_SCORE);
        }

        Set<UUID> selected = Set.copyOf(selectedList);
        Set<UUID> correctOptionIds = snapshot.getOptions().stream()
                .filter(AssessmentOptionSnapshot::isCorrect)
                .map(AssessmentOptionSnapshot::getId)
                .collect(java.util.stream.Collectors.toSet());

        if (selected.equals(correctOptionIds)) {
            BigDecimal awarded = snapshot.getMarks().setScale(2, RoundingMode.HALF_UP);
            return new QuestionScoreResult(AnswerGradingStatus.GRADED, awarded);
        }

        BigDecimal negative = snapshot.getNegativeMarks();
        if (negative == null || negative.compareTo(BigDecimal.ZERO) == 0) {
            return new QuestionScoreResult(AnswerGradingStatus.GRADED, ZERO_SCORE);
        }
        BigDecimal deducted = negative.negate().setScale(2, RoundingMode.HALF_UP);
        return new QuestionScoreResult(AnswerGradingStatus.GRADED, deducted);
    }
}

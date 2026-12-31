package com.stackup.assessment_service.attempt.service;

import com.stackup.assessment_service.assessment.model.AssessmentQuestionSnapshot;
import com.stackup.assessment_service.attempt.model.AttemptAnswer;
import com.stackup.assessment_service.attempt.model.QuestionType;
import com.stackup.assessment_service.attempt.repository.AttemptAnswerRepositoryCustom.AnswerGradingUpdate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class AttemptScoringService {

    private final Map<QuestionType, QuestionTypeHandler> handlersByType;

    public AttemptScoringService(List<QuestionTypeHandler> handlers) {
        this.handlersByType = new EnumMap<>(QuestionType.class);
        for (QuestionTypeHandler handler : handlers) {
            this.handlersByType.put(handler.supportedType(), handler);
        }
    }

    public QuestionTypeHandler getHandler(QuestionType questionType) {
        QuestionTypeHandler handler = handlersByType.get(questionType);
        if (handler == null) {
            throw new IllegalStateException("No handler registered for question type: " + questionType);
        }
        return handler;
    }

    /**
     * Scores all snapshot questions for an attempt using exact decimal arithmetic,
     * clamping the total score at {@code >= 0.00}.
     */
    public AttemptScoreSummary scoreAttempt(
            List<AssessmentQuestionSnapshot> snapshots,
            List<AttemptAnswer> existingAnswers) {
        Map<UUID, AttemptAnswer> answersBySnapshotId = existingAnswers.stream()
                .collect(Collectors.toMap(AttemptAnswer::getQuestionSnapshotId, Function.identity()));

        BigDecimal rawTotal = BigDecimal.ZERO;
        BigDecimal maxScore = BigDecimal.ZERO;
        List<AnswerGradingUpdate> updates = new ArrayList<>(existingAnswers.size());

        for (AssessmentQuestionSnapshot snapshot : snapshots) {
            maxScore = maxScore.add(snapshot.getMarks());

            AttemptAnswer answer = answersBySnapshotId.get(snapshot.getId());
            QuestionType questionType = answer != null ? answer.getQuestionType() : QuestionType.MCQ;
            QuestionScoreResult result = getHandler(questionType).score(snapshot, answer);

            if (result.marksAwarded() != null) {
                rawTotal = rawTotal.add(result.marksAwarded());
            }
            if (answer != null) {
                updates.add(new AnswerGradingUpdate(
                        answer.getId(),
                        result.gradingStatus(),
                        result.marksAwarded()));
            }
        }

        BigDecimal clampedTotal = rawTotal.max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        return new AttemptScoreSummary(
                clampedTotal,
                maxScore.setScale(2, RoundingMode.HALF_UP),
                updates);
    }

    public record AttemptScoreSummary(
            BigDecimal totalScore,
            BigDecimal maxScore,
            List<AnswerGradingUpdate> answerUpdates) {
    }
}

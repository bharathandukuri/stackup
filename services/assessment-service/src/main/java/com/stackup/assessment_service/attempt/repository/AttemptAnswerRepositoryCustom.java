package com.stackup.assessment_service.attempt.repository;

import com.stackup.assessment_service.attempt.model.AnswerGradingStatus;
import com.stackup.assessment_service.attempt.model.QuestionType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface AttemptAnswerRepositoryCustom {

    UpsertAnswerOutcome upsertAnswerIfNewer(
            UUID attemptId,
            UUID questionSnapshotId,
            QuestionType questionType,
            String answerPayloadJson,
            long sessionEpoch,
            long clientSeq,
            Instant now);

    boolean matchesExistingAnswer(
            UUID attemptId,
            UUID questionSnapshotId,
            long sessionEpoch,
            long clientSeq,
            String answerPayloadJson);

    int batchUpdateGradingResults(List<AnswerGradingUpdate> updates, Instant now);

    int countAnsweredByAttemptId(UUID attemptId);

    enum UpsertAnswerOutcome {
        APPLIED,
        QUESTION_NOT_IN_ASSESSMENT,
        STALE_OR_DUPLICATE
    }

    record AnswerGradingUpdate(
            UUID answerId,
            AnswerGradingStatus gradingStatus,
            BigDecimal marksAwarded) {
    }
}

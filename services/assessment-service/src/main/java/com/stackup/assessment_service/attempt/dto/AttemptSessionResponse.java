package com.stackup.assessment_service.attempt.dto;

import com.stackup.assessment_service.attempt.model.AttemptStatus;
import com.stackup.assessment_service.attempt.model.QuestionType;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record AttemptSessionResponse(
        UUID attemptId,
        UUID assessmentId,
        String title,
        String description,
        String instructionsMarkdown,
        int durationMinutes,
        Instant startsAt,
        Instant endsAt,
        Instant startedAt,
        Instant deadlineAt,
        Instant serverTime,
        UUID sessionId,
        long sessionEpoch,
        AttemptStatus status,
        SanitizedAssessmentPaper paper,
        List<SavedAnswerItem> answers) {

    public record SavedAnswerItem(
            UUID questionSnapshotId,
            QuestionType questionType,
            JsonNode answerPayload,
            long clientSeq) {
    }
}

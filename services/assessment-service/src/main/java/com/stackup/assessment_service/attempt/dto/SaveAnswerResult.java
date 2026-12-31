package com.stackup.assessment_service.attempt.dto;

import java.time.Instant;
import java.util.UUID;

public record SaveAnswerResult(
        UUID attemptId,
        UUID questionSnapshotId,
        long sessionEpoch,
        long clientSeq,
        Instant savedAt) {
}

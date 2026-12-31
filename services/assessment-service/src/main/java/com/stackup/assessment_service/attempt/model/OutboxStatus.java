package com.stackup.assessment_service.attempt.model;

public enum OutboxStatus {
    PENDING,
    PROCESSING,
    SENT,
    FAILED,
    SKIPPED
}

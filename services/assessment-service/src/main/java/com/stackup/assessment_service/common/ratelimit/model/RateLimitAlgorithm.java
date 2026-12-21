package com.stackup.assessment_service.common.ratelimit.model;

/**
 * Supported Redis-backed rate limiting algorithms.
 */
public enum RateLimitAlgorithm {
    SLIDING_WINDOW,
    TOKEN_BUCKET
}

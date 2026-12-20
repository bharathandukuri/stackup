package com.stackup.assessment_service.common.ratelimit.model;

/**
 * Behavior when Redis is unavailable while evaluating a rate limit rule.
 */
public enum RateLimitFailMode {
    DEFAULT,
    FAIL_CLOSED,
    FAIL_OPEN
}

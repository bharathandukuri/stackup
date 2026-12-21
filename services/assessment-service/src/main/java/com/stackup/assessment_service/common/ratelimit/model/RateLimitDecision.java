package com.stackup.assessment_service.common.ratelimit.model;

/**
 * Result of evaluating a rate limit rule against Redis.
 */
public record RateLimitDecision(
        boolean allowed,
        int limit,
        long remaining,
        long resetSeconds,
        long retryAfterSeconds,
        boolean redisError,
        boolean failClosed
) {
    public static RateLimitDecision bypassed(int limit) {
        return new RateLimitDecision(true, limit, limit, 0L, 0L, false, false);
    }

    public static RateLimitDecision redisFailure(int limit, boolean failClosed) {
        return failClosed
                ? new RateLimitDecision(false, limit, 0L, 5L, 5L, true, true)
                : new RateLimitDecision(true, limit, limit, 0L, 0L, true, false);
    }
}

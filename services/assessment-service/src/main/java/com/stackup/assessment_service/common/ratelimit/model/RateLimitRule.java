package com.stackup.assessment_service.common.ratelimit.model;

import org.springframework.util.Assert;

import java.time.Duration;

/**
 * Effective rate limit rule parameters after applying configuration overrides.
 */
public record RateLimitRule(
        String name,
        RateLimitAlgorithm algorithm,
        int limit,
        Duration window,
        int refillTokens,
        boolean failClosed,
        boolean enabled
) {
    public RateLimitRule {
        Assert.hasText(name, "Rule name must not be blank");
        Assert.notNull(algorithm, "Algorithm must not be null");
        Assert.isTrue(limit > 0, "Limit must be positive");
        Assert.notNull(window, "Window must not be null");
        Assert.isTrue(!window.isNegative() && !window.isZero(), "Window must be positive");
        Assert.isTrue(refillTokens > 0, "Refill tokens must be positive");
    }
}

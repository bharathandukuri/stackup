package com.stackup.assessment_service.common.ratelimit.service;

import com.stackup.assessment_service.common.ratelimit.config.RateLimitProperties;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitAlgorithm;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitDecision;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitRule;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.util.Assert;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Evaluates sliding-window and token-bucket rate limit rules atomically in Redis
 * using {@code redis.call('TIME')} and records Micrometer counters.
 */
@Service
public class RateLimitService {

    public static final String KEY_PREFIX = "rl:";
    public static final String METRIC_ALLOWED = "rate_limit.requests.allowed";
    public static final String METRIC_BLOCKED = "rate_limit.requests.blocked";
    public static final String METRIC_REDIS_ERRORS = "rate_limit.redis.errors";

    private static final Logger log = LoggerFactory.getLogger(RateLimitService.class);

    private final StringRedisTemplate redisTemplate;
    private final RateLimitProperties properties;
    private final MeterRegistry meterRegistry;
    private final DefaultRedisScript<List> slidingWindowScript;
    private final DefaultRedisScript<List> tokenBucketScript;

    public RateLimitService(
            StringRedisTemplate redisTemplate,
            RateLimitProperties properties,
            ObjectProvider<MeterRegistry> meterRegistryProvider) {
        this.redisTemplate = redisTemplate;
        this.properties = properties;
        this.meterRegistry = meterRegistryProvider.getIfAvailable();
        this.slidingWindowScript = loadScript("redis/sliding-window.lua");
        this.tokenBucketScript = loadScript("redis/token-bucket.lua");
    }

    public RateLimitDecision evaluate(RateLimitRule rule, String resolvedKey) {
        Assert.notNull(rule, "Rate limit rule must not be null");
        Assert.hasText(resolvedKey, "Resolved key must not be blank");

        if (!properties.isEnabled() || !rule.enabled()) {
            return RateLimitDecision.bypassed(rule.limit());
        }

        String algorithmTag = rule.algorithm().name().toLowerCase(Locale.ROOT);
        String redisKey = buildRedisKey(rule, resolvedKey);

        try {
            List<?> rawResult = executeScript(rule, redisKey);
            if (rawResult == null || rawResult.size() < 4) {
                throw new IllegalStateException("Unexpected Redis rate-limit script output");
            }

            boolean allowed = toLong(rawResult.get(0)) == 1L;
            long remaining = Math.max(0L, toLong(rawResult.get(1)));
            long resetSeconds = Math.max(0L, toLong(rawResult.get(2)));
            long retryAfterSeconds = Math.max(0L, toLong(rawResult.get(3)));

            incrementCounter(allowed ? METRIC_ALLOWED : METRIC_BLOCKED, rule.name(), algorithmTag);
            return new RateLimitDecision(
                    allowed,
                    rule.limit(),
                    remaining,
                    resetSeconds,
                    retryAfterSeconds,
                    false,
                    rule.failClosed());
        } catch (RuntimeException ex) {
            log.warn("Rate limit evaluation failed for rule '{}' (failClosed={}): {}",
                    rule.name(), rule.failClosed(), ex.getMessage());
            incrementRedisErrorCounter(rule.name(), algorithmTag, rule.failClosed());
            return RateLimitDecision.redisFailure(rule.limit(), rule.failClosed());
        }
    }

    private List<?> executeScript(RateLimitRule rule, String redisKey) {
        String windowMs = String.valueOf(rule.window().toMillis());
        if (rule.algorithm() == RateLimitAlgorithm.SLIDING_WINDOW) {
            return redisTemplate.execute(
                    slidingWindowScript,
                    List.of(redisKey),
                    String.valueOf(rule.limit()),
                    windowMs,
                    UUID.randomUUID().toString());
        }
        return redisTemplate.execute(
                tokenBucketScript,
                List.of(redisKey),
                String.valueOf(rule.limit()),
                String.valueOf(rule.refillTokens()),
                windowMs);
    }

    public static String buildRedisKey(RateLimitRule rule, String resolvedKey) {
        String algoPrefix = rule.algorithm() == RateLimitAlgorithm.SLIDING_WINDOW ? "sw:" : "tb:";
        return KEY_PREFIX + algoPrefix + rule.name() + ":" + resolvedKey;
    }

    private void incrementCounter(String metricName, String ruleName, String algorithm) {
        if (meterRegistry == null) {
            return;
        }
        meterRegistry.counter(metricName, "rule", ruleName, "algorithm", algorithm).increment();
    }

    private void incrementRedisErrorCounter(String ruleName, String algorithm, boolean failClosed) {
        if (meterRegistry == null) {
            return;
        }
        meterRegistry.counter(
                METRIC_REDIS_ERRORS,
                "rule", ruleName,
                "algorithm", algorithm,
                "fail_mode", failClosed ? "fail_closed" : "fail_open"
        ).increment();
    }

    private long toLong(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        return Long.parseLong(String.valueOf(value));
    }

    private static DefaultRedisScript<List> loadScript(String path) {
        DefaultRedisScript<List> script = new DefaultRedisScript<>();
        script.setLocation(new ClassPathResource(path));
        script.setResultType(List.class);
        return script;
    }
}

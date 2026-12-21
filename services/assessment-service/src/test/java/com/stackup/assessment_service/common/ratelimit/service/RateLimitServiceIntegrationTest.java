package com.stackup.assessment_service.common.ratelimit.service;

import com.stackup.assessment_service.common.ratelimit.model.RateLimitAlgorithm;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitDecision;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitRule;
import com.stackup.assessment_service.testsupport.AbstractIntegrationTest;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@TestPropertySource(properties = "app.rate-limit.enabled=true")
class RateLimitServiceIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private RateLimitService rateLimitService;

    @Autowired
    private MeterRegistry meterRegistry;

    @Test
    void slidingWindowEnforcesLimitAndDoesNotModifyTtlOnBlockedRequests() throws InterruptedException {
        RateLimitRule rule = new RateLimitRule(
                "test-sw",
                RateLimitAlgorithm.SLIDING_WINDOW,
                3,
                Duration.ofSeconds(10),
                3,
                true,
                true);
        String redisKey = RateLimitService.buildRedisKey(rule, "ip:1.2.3.4");

        RateLimitDecision first = rateLimitService.evaluate(rule, "ip:1.2.3.4");
        RateLimitDecision second = rateLimitService.evaluate(rule, "ip:1.2.3.4");
        RateLimitDecision third = rateLimitService.evaluate(rule, "ip:1.2.3.4");

        assertThat(first.allowed()).isTrue();
        assertThat(first.remaining()).isEqualTo(2);
        assertThat(second.allowed()).isTrue();
        assertThat(second.remaining()).isEqualTo(1);
        assertThat(third.allowed()).isTrue();
        assertThat(third.remaining()).isZero();

        Long ttlBeforeBlock = stringRedisTemplate.getExpire(redisKey, TimeUnit.MILLISECONDS);
        assertThat(ttlBeforeBlock).isNotNull().isBetween(1L, 10_000L);

        Thread.sleep(150);

        RateLimitDecision blocked = rateLimitService.evaluate(rule, "ip:1.2.3.4");
        assertThat(blocked.allowed()).isFalse();
        assertThat(blocked.remaining()).isZero();
        assertThat(blocked.retryAfterSeconds()).isPositive();

        Long ttlAfterBlock = stringRedisTemplate.getExpire(redisKey, TimeUnit.MILLISECONDS);
        assertThat(ttlAfterBlock).isNotNull().isLessThan(ttlBeforeBlock);
    }

    @Test
    void slidingWindowRollsOverAfterWindowExpires() throws InterruptedException {
        RateLimitRule rule = new RateLimitRule(
                "test-sw-rollover",
                RateLimitAlgorithm.SLIDING_WINDOW,
                2,
                Duration.ofMillis(400),
                2,
                true,
                true);

        assertThat(rateLimitService.evaluate(rule, "ip:5.6.7.8").allowed()).isTrue();
        assertThat(rateLimitService.evaluate(rule, "ip:5.6.7.8").allowed()).isTrue();
        assertThat(rateLimitService.evaluate(rule, "ip:5.6.7.8").allowed()).isFalse();

        Thread.sleep(450);

        RateLimitDecision afterWindow = rateLimitService.evaluate(rule, "ip:5.6.7.8");
        assertThat(afterWindow.allowed()).isTrue();
        assertThat(afterWindow.remaining()).isEqualTo(1);
    }

    @Test
    void tokenBucketSupportsBurstRefillAndSlowRefillIdleTtl() throws InterruptedException {
        RateLimitRule normalRule = new RateLimitRule(
                "test-tb-normal",
                RateLimitAlgorithm.TOKEN_BUCKET,
                3,
                Duration.ofMillis(600),
                3,
                false,
                true);
        String normalRedisKey = RateLimitService.buildRedisKey(normalRule, "user:1");

        assertThat(rateLimitService.evaluate(normalRule, "user:1").allowed()).isTrue();
        assertThat(rateLimitService.evaluate(normalRule, "user:1").allowed()).isTrue();
        assertThat(rateLimitService.evaluate(normalRule, "user:1").allowed()).isTrue();
        assertThat(rateLimitService.evaluate(normalRule, "user:1").allowed()).isFalse();

        Long normalTtl = stringRedisTemplate.getExpire(normalRedisKey, TimeUnit.MILLISECONDS);
        assertThat(normalTtl).isNotNull().isBetween(900L, 1_200L);

        Thread.sleep(250);
        assertThat(rateLimitService.evaluate(normalRule, "user:1").allowed()).isTrue();

        RateLimitRule slowRule = new RateLimitRule(
                "test-tb-slow",
                RateLimitAlgorithm.TOKEN_BUCKET,
                10,
                Duration.ofSeconds(10),
                1,
                false,
                true);
        String slowRedisKey = RateLimitService.buildRedisKey(slowRule, "user:2");

        assertThat(rateLimitService.evaluate(slowRule, "user:2").allowed()).isTrue();
        Long slowTtl = stringRedisTemplate.getExpire(slowRedisKey, TimeUnit.MILLISECONDS);
        assertThat(slowTtl).isNotNull().isBetween(90_000L, 100_000L);
    }

    @Test
    void recordsMicrometerAllowedAndBlockedCounters() {
        RateLimitRule rule = new RateLimitRule(
                "test-metrics",
                RateLimitAlgorithm.SLIDING_WINDOW,
                1,
                Duration.ofSeconds(5),
                1,
                true,
                true);

        rateLimitService.evaluate(rule, "ip:9.9.9.9");
        rateLimitService.evaluate(rule, "ip:9.9.9.9");

        double allowedCount = meterRegistry
                .counter(RateLimitService.METRIC_ALLOWED, "rule", "test-metrics", "algorithm", "sliding_window")
                .count();
        double blockedCount = meterRegistry
                .counter(RateLimitService.METRIC_BLOCKED, "rule", "test-metrics", "algorithm", "sliding_window")
                .count();

        assertThat(allowedCount).isEqualTo(1.0);
        assertThat(blockedCount).isEqualTo(1.0);
    }
}

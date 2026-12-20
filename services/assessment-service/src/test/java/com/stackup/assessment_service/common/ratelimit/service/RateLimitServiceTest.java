package com.stackup.assessment_service.common.ratelimit.service;

import com.stackup.assessment_service.common.ratelimit.config.RateLimitProperties;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitAlgorithm;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitDecision;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitRule;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RateLimitServiceTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    private RateLimitProperties properties;
    private SimpleMeterRegistry meterRegistry;
    private RateLimitService rateLimitService;

    @BeforeEach
    void setUp() {
        properties = new RateLimitProperties();
        meterRegistry = new SimpleMeterRegistry();
        @SuppressWarnings("unchecked")
        ObjectProvider<io.micrometer.core.instrument.MeterRegistry> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(meterRegistry);
        rateLimitService = new RateLimitService(redisTemplate, properties, provider);
    }

    @Test
    void bypassesRedisWhenGloballyDisabledOrRuleDisabled() {
        RateLimitRule enabledRule = new RateLimitRule(
                "r1", RateLimitAlgorithm.SLIDING_WINDOW, 5, Duration.ofMinutes(1), 5, true, true);
        RateLimitRule disabledRule = new RateLimitRule(
                "r2", RateLimitAlgorithm.SLIDING_WINDOW, 5, Duration.ofMinutes(1), 5, true, false);

        properties.setEnabled(false);
        RateLimitDecision globalDisabled = rateLimitService.evaluate(enabledRule, "ip:1.1.1.1");
        assertThat(globalDisabled.allowed()).isTrue();
        assertThat(globalDisabled.remaining()).isEqualTo(5);

        properties.setEnabled(true);
        RateLimitDecision ruleDisabled = rateLimitService.evaluate(disabledRule, "ip:1.1.1.1");
        assertThat(ruleDisabled.allowed()).isTrue();

        verifyNoInteractions(redisTemplate);
    }

    @Test
    void failClosedBlocksAndRecordsRedisErrorMetricWhenRedisFails() {
        RateLimitRule rule = new RateLimitRule(
                "auth-login-ip", RateLimitAlgorithm.SLIDING_WINDOW, 10, Duration.ofMinutes(1), 10, true, true);
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any()))
                .thenThrow(new QueryTimeoutException("Redis down"));

        RateLimitDecision decision = rateLimitService.evaluate(rule, "ip:1.1.1.1");

        assertThat(decision.allowed()).isFalse();
        assertThat(decision.redisError()).isTrue();
        assertThat(decision.failClosed()).isTrue();
        assertThat(decision.retryAfterSeconds()).isPositive();
        assertThat(meterRegistry.counter(
                RateLimitService.METRIC_REDIS_ERRORS,
                "rule", "auth-login-ip",
                "algorithm", "sliding_window",
                "fail_mode", "fail_closed").count()).isEqualTo(1.0);
    }

    @Test
    void failOpenAllowsAndRecordsRedisErrorMetricWhenRedisFails() {
        RateLimitRule rule = new RateLimitRule(
                "auth-me", RateLimitAlgorithm.TOKEN_BUCKET, 60, Duration.ofMinutes(1), 60, false, true);
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any()))
                .thenThrow(new QueryTimeoutException("Redis down"));

        RateLimitDecision decision = rateLimitService.evaluate(rule, "user:abc");

        assertThat(decision.allowed()).isTrue();
        assertThat(decision.redisError()).isTrue();
        assertThat(decision.failClosed()).isFalse();
        assertThat(meterRegistry.counter(
                RateLimitService.METRIC_REDIS_ERRORS,
                "rule", "auth-me",
                "algorithm", "token_bucket",
                "fail_mode", "fail_open").count()).isEqualTo(1.0);
    }

    @Test
    void evaluatesAllowedAndBlockedScriptOutputsAndValidatesInputs() {
        RateLimitRule rule = new RateLimitRule(
                "auth-login-email", RateLimitAlgorithm.SLIDING_WINDOW, 5, Duration.ofMinutes(1), 5, true, true);
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any()))
                .thenReturn(List.of(1L, 4L, 60L, 0L))
                .thenReturn(List.of(0L, 0L, 42L, 42L));

        RateLimitDecision allowed = rateLimitService.evaluate(rule, "email:hash");
        RateLimitDecision blocked = rateLimitService.evaluate(rule, "email:hash");

        assertThat(allowed.allowed()).isTrue();
        assertThat(allowed.remaining()).isEqualTo(4L);
        assertThat(blocked.allowed()).isFalse();
        assertThat(blocked.retryAfterSeconds()).isEqualTo(42L);

        assertThat(meterRegistry.counter(
                RateLimitService.METRIC_ALLOWED,
                "rule", "auth-login-email",
                "algorithm", "sliding_window").count()).isEqualTo(1.0);
        assertThat(meterRegistry.counter(
                RateLimitService.METRIC_BLOCKED,
                "rule", "auth-login-email",
                "algorithm", "sliding_window").count()).isEqualTo(1.0);

        assertThatThrownBy(() -> rateLimitService.evaluate(null, "ip:1.1.1.1"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rateLimitService.evaluate(rule, "   "))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

package com.stackup.assessment_service.common.ratelimit.web;

import com.stackup.assessment_service.common.ratelimit.annotation.RateLimit;
import com.stackup.assessment_service.common.ratelimit.config.RateLimitProperties;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitAlgorithm;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitDecision;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitFailMode;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitRule;
import com.stackup.assessment_service.common.ratelimit.resolver.ClientIpResolver;
import com.stackup.assessment_service.common.ratelimit.resolver.IpKeyResolver;
import com.stackup.assessment_service.common.ratelimit.resolver.NormalizedLoginEmailKeyResolver;
import com.stackup.assessment_service.common.ratelimit.resolver.UserKeyResolver;
import com.stackup.assessment_service.common.ratelimit.resolver.UserOrIpKeyResolver;
import com.stackup.assessment_service.common.ratelimit.service.RateLimitService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RateLimitInterceptorTest {

    @Mock
    private RateLimitService rateLimitService;

    private RateLimitProperties properties;
    private RateLimitInterceptor interceptor;

    @BeforeEach
    void setUp() {
        properties = new RateLimitProperties();
        ClientIpResolver ipResolver = new ClientIpResolver();
        IpKeyResolver ipKeyResolver = new IpKeyResolver(ipResolver);
        UserOrIpKeyResolver userOrIpKeyResolver = new UserOrIpKeyResolver(new UserKeyResolver(), ipKeyResolver);
        NormalizedLoginEmailKeyResolver emailKeyResolver =
                new NormalizedLoginEmailKeyResolver(JsonMapper.builder().build());

        interceptor = new RateLimitInterceptor(
                properties,
                rateLimitService,
                List.of(ipKeyResolver, userOrIpKeyResolver, emailKeyResolver),
                userOrIpKeyResolver,
                JsonMapper.builder().build());
    }

    @Test
    void stackedRulesEvaluateStrictEmailRuleFirstAndReturn429WithHeaders() throws Exception {
        HandlerMethod handler = new HandlerMethod(
                new StackedController(),
                StackedController.class.getDeclaredMethod("login"));

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/auth/login");
        request.setRemoteAddr("203.0.113.25");
        request.setAttribute(
                LoginBodyCachingFilter.CACHED_BODY_ATTR,
                "{\"email\":\"User@Example.com\"}".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse response = new MockHttpServletResponse();

        when(rateLimitService.evaluate(any(), any()))
                .thenReturn(new RateLimitDecision(false, 5, 0L, 45L, 45L, false, true));

        boolean allowed = interceptor.preHandle(request, response, handler);

        assertThat(allowed).isFalse();
        assertThat(response.getStatus()).isEqualTo(429);
        assertThat(response.getHeader("Retry-After")).isEqualTo("45");
        assertThat(response.getHeader(RateLimitInterceptor.HEADER_LIMIT)).isEqualTo("5");
        assertThat(response.getHeader(RateLimitInterceptor.HEADER_REMAINING)).isEqualTo("0");
        assertThat(response.getContentAsString()).contains("\"code\":\"RATE_LIMIT_EXCEEDED\"");

        InOrder order = inOrder(rateLimitService);
        order.verify(rateLimitService).evaluate(
                eq(new RateLimitRule(
                        "auth-login-email",
                        RateLimitAlgorithm.SLIDING_WINDOW,
                        5,
                        Duration.ofMinutes(1),
                        5,
                        true,
                        true)),
                org.mockito.ArgumentMatchers.startsWith("email:"));
        order.verifyNoMoreInteractions();
    }

    @Test
    void returns503WhenRedisFailsClosedAndAllowsWhenFailOpen() throws Exception {
        HandlerMethod handler = new HandlerMethod(
                new StackedController(),
                StackedController.class.getDeclaredMethod("login"));

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/auth/login");
        request.setRemoteAddr("203.0.113.25");
        MockHttpServletResponse response = new MockHttpServletResponse();

        when(rateLimitService.evaluate(any(), eq("ip:203.0.113.25")))
                .thenReturn(RateLimitDecision.redisFailure(10, true));

        boolean allowed = interceptor.preHandle(request, response, handler);

        assertThat(allowed).isFalse();
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getHeader("Retry-After")).isEqualTo("5");
        assertThat(response.getContentAsString()).contains("\"code\":\"SERVICE_UNAVAILABLE\"");

        HandlerMethod fallbackHandler = new HandlerMethod(
                new UnannotatedController(),
                UnannotatedController.class.getDeclaredMethod("endpoint"));
        MockHttpServletResponse okResponse = new MockHttpServletResponse();
        when(rateLimitService.evaluate(any(), eq("ip:203.0.113.25")))
                .thenReturn(RateLimitDecision.redisFailure(60, false));

        assertThat(interceptor.preHandle(request, okResponse, fallbackHandler)).isTrue();
    }

    @Test
    void appliesPropertyOverridesAndSkipsOptionsRequests() throws Exception {
        RateLimitProperties.RuleOverride override = new RateLimitProperties.RuleOverride();
        override.setLimit(99);
        override.setWindow(Duration.ofSeconds(30));
        override.setFailMode(RateLimitFailMode.FAIL_OPEN);
        properties.getRules().put("custom-rule", override);

        HandlerMethod handler = new HandlerMethod(
                new CustomController(),
                CustomController.class.getDeclaredMethod("endpoint"));

        MockHttpServletRequest optionsReq = new MockHttpServletRequest("OPTIONS", "/custom");
        assertThat(interceptor.preHandle(optionsReq, new MockHttpServletResponse(), handler)).isTrue();
        verifyNoInteractions(rateLimitService);

        MockHttpServletRequest getReq = new MockHttpServletRequest("GET", "/custom");
        getReq.setRemoteAddr("198.51.100.1");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(rateLimitService.evaluate(any(), eq("ip:198.51.100.1")))
                .thenReturn(new RateLimitDecision(true, 99, 98L, 30L, 0L, false, false));

        assertThat(interceptor.preHandle(getReq, response, handler)).isTrue();
        assertThat(response.getHeader(RateLimitInterceptor.HEADER_LIMIT)).isEqualTo("99");
        assertThat(response.getHeader(RateLimitInterceptor.HEADER_REMAINING)).isEqualTo("98");

        verify(rateLimitService).evaluate(
                new RateLimitRule(
                        "custom-rule",
                        RateLimitAlgorithm.TOKEN_BUCKET,
                        99,
                        Duration.ofSeconds(30),
                        99,
                        false,
                        true),
                "ip:198.51.100.1");
    }

    static class StackedController {
        @RateLimit(
                name = "auth-login-email",
                algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
                limit = 5,
                window = 1,
                unit = ChronoUnit.MINUTES,
                failMode = RateLimitFailMode.FAIL_CLOSED,
                keyResolver = NormalizedLoginEmailKeyResolver.class)
        @RateLimit(
                name = "auth-login-ip",
                algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
                limit = 10,
                window = 1,
                unit = ChronoUnit.MINUTES,
                failMode = RateLimitFailMode.FAIL_CLOSED,
                keyResolver = IpKeyResolver.class)
        void login() {
        }
    }

    static class CustomController {
        @RateLimit(
                name = "custom-rule",
                algorithm = RateLimitAlgorithm.TOKEN_BUCKET,
                limit = 10,
                window = 1,
                unit = ChronoUnit.MINUTES,
                failMode = RateLimitFailMode.FAIL_CLOSED)
        void endpoint() {
        }
    }

    static class UnannotatedController {
        void endpoint() {
        }
    }
}

package com.stackup.assessment_service.common.ratelimit.web;

import com.stackup.assessment_service.common.exception.ApiErrorResponse;
import com.stackup.assessment_service.common.exception.ErrorCode;
import com.stackup.assessment_service.common.ratelimit.annotation.RateLimit;
import com.stackup.assessment_service.common.ratelimit.config.RateLimitProperties;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitAlgorithm;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitDecision;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitRule;
import com.stackup.assessment_service.common.ratelimit.resolver.RateLimitKeyResolver;
import com.stackup.assessment_service.common.ratelimit.resolver.UserOrIpKeyResolver;
import com.stackup.assessment_service.common.ratelimit.service.RateLimitService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Enforces {@link RateLimit} annotations (and default fallback limits for unannotated endpoints)
 * on Spring MVC handlers, returning structured 429 or 503 {@link ApiErrorResponse} payloads.
 */
public class RateLimitInterceptor implements HandlerInterceptor {

    public static final String HEADER_LIMIT = "X-RateLimit-Limit";
    public static final String HEADER_REMAINING = "X-RateLimit-Remaining";
    public static final String HEADER_RESET = "X-RateLimit-Reset";

    private final RateLimitProperties properties;
    private final RateLimitService rateLimitService;
    private final ObjectMapper objectMapper;
    private final Map<Class<? extends RateLimitKeyResolver>, RateLimitKeyResolver> resolversByType;
    private final UserOrIpKeyResolver defaultKeyResolver;

    public RateLimitInterceptor(
            RateLimitProperties properties,
            RateLimitService rateLimitService,
            List<RateLimitKeyResolver> keyResolvers,
            UserOrIpKeyResolver defaultKeyResolver,
            ObjectMapper objectMapper) {
        this.properties = properties;
        this.rateLimitService = rateLimitService;
        this.defaultKeyResolver = defaultKeyResolver;
        this.objectMapper = objectMapper;
        this.resolversByType = keyResolvers.stream()
                .collect(Collectors.toMap(
                        RateLimitKeyResolver::getClass,
                        Function.identity(),
                        (first, ignored) -> first));
    }

    @Override
    public boolean preHandle(
            HttpServletRequest request,
            HttpServletResponse response,
            Object handler) throws Exception {

        if (!properties.isEnabled()
                || "OPTIONS".equalsIgnoreCase(request.getMethod())
                || !(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }

        List<BoundRule> rules = resolveRules(handlerMethod);
        if (rules.isEmpty()) {
            return true;
        }

        RateLimitDecision headerDecision = null;
        for (BoundRule bound : rules) {
            if (!bound.rule().enabled()) {
                continue;
            }

            Optional<String> resolvedKey = bound.resolver().resolveKey(request, handlerMethod, bound.annotation());
            if (resolvedKey.isEmpty()) {
                continue;
            }

            RateLimitDecision decision = rateLimitService.evaluate(bound.rule(), resolvedKey.get());
            if (!decision.allowed()) {
                writeHeaders(response, decision);
                writeRejectedResponse(request, response, decision);
                return false;
            }

            if (headerDecision == null || decision.remaining() <= headerDecision.remaining()) {
                headerDecision = decision;
            }
        }

        if (headerDecision != null) {
            writeHeaders(response, headerDecision);
        }
        return true;
    }

    private List<BoundRule> resolveRules(HandlerMethod handlerMethod) {
        RateLimit[] annotations = handlerMethod.getMethod().getAnnotationsByType(RateLimit.class);
        if (annotations.length == 0) {
            annotations = handlerMethod.getBeanType().getAnnotationsByType(RateLimit.class);
        }

        if (annotations.length == 0) {
            RateLimitProperties.DefaultRule fallback = properties.getDefaultRule();
            if (!fallback.isEnabled()) {
                return List.of();
            }
            RateLimitRule effective = applyOverride("default", new RateLimitRule(
                    "default",
                    fallback.getAlgorithm(),
                    fallback.getLimit(),
                    fallback.getWindow(),
                    fallback.getRefillTokens(),
                    properties.resolveFailClosed(fallback.getFailMode()),
                    fallback.isEnabled()));
            return List.of(new BoundRule(effective, null, defaultKeyResolver));
        }

        List<BoundRule> boundRules = new ArrayList<>(annotations.length);
        for (RateLimit annotation : annotations) {
            String ruleName = resolveRuleName(handlerMethod, annotation);
            Duration baseWindow = Duration.of(annotation.window(), annotation.unit());
            int baseRefill = annotation.refillTokens() > 0 ? annotation.refillTokens() : annotation.limit();
            RateLimitRule baseRule = new RateLimitRule(
                    ruleName,
                    annotation.algorithm(),
                    annotation.limit(),
                    baseWindow,
                    baseRefill,
                    properties.resolveFailClosed(annotation.failMode()),
                    true);
            RateLimitRule effectiveRule = applyOverride(ruleName, baseRule);
            RateLimitKeyResolver resolver = selectResolver(annotation.keyResolver());
            boundRules.add(new BoundRule(effectiveRule, annotation, resolver));
        }
        return boundRules;
    }

    private RateLimitRule applyOverride(String ruleName, RateLimitRule baseRule) {
        RateLimitProperties.RuleOverride override = properties.getRules().get(ruleName);
        if (override == null) {
            return baseRule;
        }
        int limit = override.getLimit() != null ? override.getLimit() : baseRule.limit();
        Duration window = override.getWindow() != null ? override.getWindow() : baseRule.window();
        int refillTokens = override.getRefillTokens() != null
                ? override.getRefillTokens()
                : (baseRule.algorithm() == RateLimitAlgorithm.TOKEN_BUCKET && override.getLimit() != null
                        ? limit
                        : baseRule.refillTokens());
        boolean failClosed = override.getFailMode() != null
                ? properties.resolveFailClosed(override.getFailMode())
                : baseRule.failClosed();
        boolean enabled = override.getEnabled() != null ? override.getEnabled() : baseRule.enabled();

        return new RateLimitRule(
                ruleName,
                baseRule.algorithm(),
                limit,
                window,
                refillTokens,
                failClosed,
                enabled);
    }

    private RateLimitKeyResolver selectResolver(Class<? extends RateLimitKeyResolver> resolverClass) {
        if (resolverClass == RateLimitKeyResolver.class) {
            return defaultKeyResolver;
        }
        RateLimitKeyResolver resolver = resolversByType.get(resolverClass);
        if (resolver == null) {
            throw new IllegalStateException("No RateLimitKeyResolver bean found for " + resolverClass.getName());
        }
        return resolver;
    }

    private String resolveRuleName(HandlerMethod handlerMethod, RateLimit annotation) {
        if (!annotation.name().isBlank()) {
            return annotation.name().trim();
        }
        return handlerMethod.getBeanType().getSimpleName() + "." + handlerMethod.getMethod().getName();
    }

    private void writeHeaders(HttpServletResponse response, RateLimitDecision decision) {
        if (!properties.isIncludeHeaders()) {
            return;
        }
        response.setHeader(HEADER_LIMIT, String.valueOf(decision.limit()));
        response.setHeader(HEADER_REMAINING, String.valueOf(decision.remaining()));
        response.setHeader(HEADER_RESET, String.valueOf(decision.resetSeconds()));
    }

    private void writeRejectedResponse(
            HttpServletRequest request,
            HttpServletResponse response,
            RateLimitDecision decision) throws IOException {
        boolean isRedisFailure = decision.redisError() && decision.failClosed();
        HttpStatus status = isRedisFailure ? HttpStatus.SERVICE_UNAVAILABLE : HttpStatus.TOO_MANY_REQUESTS;
        ErrorCode code = isRedisFailure ? ErrorCode.SERVICE_UNAVAILABLE : ErrorCode.RATE_LIMIT_EXCEEDED;
        String message = isRedisFailure
                ? "Service temporarily unavailable. Please try again shortly."
                : "Too many requests. Please wait a moment and try again.";

        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(Math.max(1L, decision.retryAfterSeconds())));
        response.setStatus(status.value());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);

        ApiErrorResponse payload = ApiErrorResponse.of(
                status.value(),
                status.getReasonPhrase(),
                code,
                message,
                request.getRequestURI());
        objectMapper.writeValue(response.getWriter(), payload);
    }

    private record BoundRule(
            RateLimitRule rule,
            RateLimit annotation,
            RateLimitKeyResolver resolver
    ) {
    }
}

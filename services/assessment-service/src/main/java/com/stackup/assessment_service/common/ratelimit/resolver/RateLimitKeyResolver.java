package com.stackup.assessment_service.common.ratelimit.resolver;

import com.stackup.assessment_service.common.ratelimit.annotation.RateLimit;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.method.HandlerMethod;

import java.util.Optional;

/**
 * Resolves the Redis rate-limit bucket identity key for an incoming request.
 * Returning {@link Optional#empty()} skips evaluating that rule for the request.
 */
public interface RateLimitKeyResolver {

    Optional<String> resolveKey(HttpServletRequest request, HandlerMethod handler, RateLimit rule);
}

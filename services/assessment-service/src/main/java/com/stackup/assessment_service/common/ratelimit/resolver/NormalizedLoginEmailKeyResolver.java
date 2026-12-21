package com.stackup.assessment_service.common.ratelimit.resolver;

import com.stackup.assessment_service.common.ratelimit.annotation.RateLimit;
import com.stackup.assessment_service.common.ratelimit.web.LoginBodyCachingFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Resolves a SHA-256 hashed rate-limit key from the normalized login email address,
 * ensuring raw PII is never stored in Redis keys.
 */
@Component
public class NormalizedLoginEmailKeyResolver implements RateLimitKeyResolver {

    private final ObjectMapper objectMapper;

    public NormalizedLoginEmailKeyResolver(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public Optional<String> resolveKey(HttpServletRequest request, HandlerMethod handler, RateLimit rule) {
        return extractNormalizedEmail(request, objectMapper)
                .map(email -> "email:" + sha256Hex(email));
    }

    public static Optional<String> extractNormalizedEmail(
            HttpServletRequest request, ObjectMapper objectMapper) {
        if (Boolean.TRUE.equals(request.getAttribute(LoginBodyCachingFilter.BODY_TOO_LARGE_ATTR))) {
            return Optional.empty();
        }
        Object attr = request.getAttribute(LoginBodyCachingFilter.CACHED_BODY_ATTR);
        if (!(attr instanceof byte[] body) || body.length == 0 || body.length > LoginBodyCachingFilter.MAX_CACHED_BYTES) {
            return Optional.empty();
        }

        try {
            Map<?, ?> payload = objectMapper.readValue(body, Map.class);
            if (payload == null) {
                return Optional.empty();
            }
            Object emailObj = payload.get("email");
            if (!(emailObj instanceof String rawEmail)) {
                return Optional.empty();
            }
            String normalized = rawEmail.trim().toLowerCase(Locale.ROOT);
            return normalized.isEmpty() ? Optional.empty() : Optional.of(normalized);
        } catch (JacksonException | IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    public static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }
}

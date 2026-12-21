package com.stackup.assessment_service.common.captcha.service;

import com.stackup.assessment_service.common.captcha.config.CaptchaProperties;
import com.stackup.assessment_service.common.ratelimit.resolver.NormalizedLoginEmailKeyResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Locale;

/**
 * Tracks recent failed login attempts per IP and normalized email in Redis
 * so Turnstile CAPTCHA is requested adaptively only after repeated failures.
 */
@Service
public class AdaptiveLoginCaptchaService {

    public static final String CAPTCHA_REQUIRED_ATTR =
            AdaptiveLoginCaptchaService.class.getName() + ".CAPTCHA_REQUIRED";

    private static final String KEY_PREFIX = "captcha:login:fail:";
    private static final Logger log = LoggerFactory.getLogger(AdaptiveLoginCaptchaService.class);

    private final StringRedisTemplate redisTemplate;
    private final CaptchaProperties properties;

    public AdaptiveLoginCaptchaService(
            StringRedisTemplate redisTemplate,
            CaptchaProperties properties) {
        this.redisTemplate = redisTemplate;
        this.properties = properties;
    }

    public boolean isCaptchaRequired(String clientIp, String rawEmail) {
        if (!properties.isEnabled()) {
            return false;
        }
        if (!properties.getLogin().isAdaptive()) {
            return true;
        }

        int threshold = properties.getLogin().getFailureThreshold();
        try {
            return readCount(ipKey(clientIp)) >= threshold
                    || readCount(emailKey(rawEmail)) >= threshold;
        } catch (DataAccessException ex) {
            log.warn("Redis unavailable during adaptive login CAPTCHA check; failClosed={}",
                    properties.isFailClosed(), ex);
            return properties.isFailClosed();
        }
    }

    public boolean recordFailure(String clientIp, String rawEmail) {
        if (!properties.isEnabled()) {
            return false;
        }
        if (!properties.getLogin().isAdaptive()) {
            return true;
        }

        int threshold = properties.getLogin().getFailureThreshold();
        Duration window = properties.getLogin().getFailureWindow();
        try {
            long ipCount = incrementWithWindow(ipKey(clientIp), window);
            long emailCount = incrementWithWindow(emailKey(rawEmail), window);
            return Math.max(ipCount, emailCount) >= threshold;
        } catch (DataAccessException ex) {
            log.warn("Redis unavailable recording login failure for adaptive CAPTCHA; failClosed={}",
                    properties.isFailClosed(), ex);
            return properties.isFailClosed();
        }
    }

    public void clearEmailFailures(String rawEmail) {
        if (!properties.isEnabled()) {
            return;
        }
        String key = emailKey(rawEmail);
        if (key == null) {
            return;
        }
        try {
            redisTemplate.delete(key);
        } catch (DataAccessException ex) {
            log.debug("Failed clearing adaptive login CAPTCHA email counter", ex);
        }
    }

    private long readCount(String key) {
        if (key == null) {
            return 0L;
        }
        String raw = redisTemplate.opsForValue().get(key);
        if (raw == null || raw.isBlank()) {
            return 0L;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ex) {
            return 0L;
        }
    }

    private long incrementWithWindow(String key, Duration window) {
        if (key == null) {
            return 0L;
        }
        Long count = redisTemplate.opsForValue().increment(key);
        long value = count != null ? count : 0L;
        if (value == 1L) {
            redisTemplate.expire(key, window);
        } else {
            Long ttlSeconds = redisTemplate.getExpire(key);
            if (ttlSeconds == null || ttlSeconds < 0) {
                redisTemplate.expire(key, window);
            }
        }
        return value;
    }

    private String ipKey(String clientIp) {
        if (clientIp == null || clientIp.isBlank() || "unknown".equalsIgnoreCase(clientIp)) {
            return null;
        }
        return KEY_PREFIX + "ip:" + NormalizedLoginEmailKeyResolver.sha256Hex(clientIp.trim());
    }

    private String emailKey(String rawEmail) {
        if (rawEmail == null) {
            return null;
        }
        String normalized = rawEmail.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            return null;
        }
        return KEY_PREFIX + "email:" + NormalizedLoginEmailKeyResolver.sha256Hex(normalized);
    }
}

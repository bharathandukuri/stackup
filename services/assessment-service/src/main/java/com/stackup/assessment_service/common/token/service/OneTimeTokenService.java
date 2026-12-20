package com.stackup.assessment_service.common.token.service;

import com.stackup.assessment_service.common.redis.RedisService;
import com.stackup.assessment_service.common.token.model.ActionTokenPayload;
import com.stackup.assessment_service.common.token.model.TokenPurpose;
import org.springframework.stereotype.Service;
import org.springframework.util.Assert;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Issues and atomically consumes SHA-256 hashed single-use action tokens stored in Redis
 * with purpose isolation and single-active-token enforcement per user and purpose.
 */
@Service
public class OneTimeTokenService {

    private static final String TOKEN_KEY_PREFIX = "auth:action:";
    private static final String ACTIVE_USER_PREFIX = "auth:action-active:";
    private static final int TOKEN_BYTE_LENGTH = 32;

    private final RedisService redisService;
    private final SecureRandom secureRandom = new SecureRandom();

    public OneTimeTokenService(RedisService redisService) {
        this.redisService = redisService;
    }

    public String issue(TokenPurpose purpose, UUID userId, String email, Duration ttl) {
        Assert.notNull(purpose, "Token purpose must not be null");
        Assert.notNull(userId, "User ID must not be null");
        Assert.hasText(email, "Email must not be blank");
        Assert.notNull(ttl, "TTL must not be null");
        Assert.isTrue(!ttl.isNegative() && !ttl.isZero(), "TTL must be positive");

        String activeKey = activeUserKey(purpose, userId);
        redisService.getAndDelete(activeKey, String.class)
                .ifPresent(previousHash -> redisService.delete(tokenKey(purpose, previousHash)));

        byte[] randomBytes = new byte[TOKEN_BYTE_LENGTH];
        secureRandom.nextBytes(randomBytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        String tokenHash = sha256Hex(rawToken);

        ActionTokenPayload payload = new ActionTokenPayload(
                userId,
                purpose,
                email.trim().toLowerCase(Locale.ROOT),
                Instant.now());

        redisService.set(tokenKey(purpose, tokenHash), payload, ttl);
        redisService.set(activeKey, tokenHash, ttl);
        return rawToken;
    }

    public Optional<ActionTokenPayload> consume(TokenPurpose purpose, String rawToken) {
        Assert.notNull(purpose, "Token purpose must not be null");
        if (rawToken == null || rawToken.isBlank()) {
            return Optional.empty();
        }

        String tokenHash = sha256Hex(rawToken.trim());
        Optional<ActionTokenPayload> payloadOpt =
                redisService.getAndDelete(tokenKey(purpose, tokenHash), ActionTokenPayload.class);
        if (payloadOpt.isEmpty()) {
            return Optional.empty();
        }

        ActionTokenPayload payload = payloadOpt.get();
        if (payload.purpose() != purpose || payload.userId() == null) {
            return Optional.empty();
        }

        String activeKey = activeUserKey(purpose, payload.userId());
        redisService.get(activeKey, String.class)
                .filter(tokenHash::equals)
                .ifPresent(ignored -> redisService.delete(activeKey));

        return Optional.of(payload);
    }

    public void revokeActive(TokenPurpose purpose, UUID userId) {
        Assert.notNull(purpose, "Token purpose must not be null");
        Assert.notNull(userId, "User ID must not be null");
        String activeKey = activeUserKey(purpose, userId);
        redisService.getAndDelete(activeKey, String.class)
                .ifPresent(hash -> redisService.delete(tokenKey(purpose, hash)));
    }

    static String tokenKey(TokenPurpose purpose, String tokenHash) {
        return TOKEN_KEY_PREFIX + purpose.keySegment() + ":" + tokenHash;
    }

    static String activeUserKey(TokenPurpose purpose, UUID userId) {
        return ACTIVE_USER_PREFIX + purpose.keySegment() + ":" + userId;
    }

    private String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }
}

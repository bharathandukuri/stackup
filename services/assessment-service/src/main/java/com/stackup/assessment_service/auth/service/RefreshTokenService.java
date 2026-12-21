package com.stackup.assessment_service.auth.service;

import com.stackup.assessment_service.auth.config.AuthProperties;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
public class RefreshTokenService {

    private static final String TOKEN_PREFIX = "auth:refresh:";
    private static final String USER_TOKENS_PREFIX = "auth:user-refresh:";
    private static final int TOKEN_BYTE_LENGTH = 32;

    private final StringRedisTemplate redisTemplate;
    private final AuthProperties authProperties;
    private final SecureRandom secureRandom = new SecureRandom();

    public RefreshTokenService(StringRedisTemplate redisTemplate, AuthProperties authProperties) {
        this.redisTemplate = redisTemplate;
        this.authProperties = authProperties;
    }

    public String issue(UUID userId) {
        byte[] randomBytes = new byte[TOKEN_BYTE_LENGTH];
        secureRandom.nextBytes(randomBytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        String tokenHash = sha256Hex(rawToken);
        Duration ttl = authProperties.refreshTokenTtl();

        redisTemplate.opsForValue().set(TOKEN_PREFIX + tokenHash, userId.toString(), ttl);

        String userSetKey = USER_TOKENS_PREFIX + userId;
        redisTemplate.opsForSet().add(userSetKey, tokenHash);
        redisTemplate.expire(userSetKey, ttl);

        return rawToken;
    }

    public Optional<UUID> consume(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return Optional.empty();
        }

        String tokenHash = sha256Hex(rawToken);
        String userIdRaw = redisTemplate.opsForValue().getAndDelete(TOKEN_PREFIX + tokenHash);
        if (userIdRaw == null) {
            return Optional.empty();
        }

        UUID userId = UUID.fromString(userIdRaw);
        redisTemplate.opsForSet().remove(USER_TOKENS_PREFIX + userId, tokenHash);
        return Optional.of(userId);
    }

    public void revoke(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return;
        }
        String tokenHash = sha256Hex(rawToken);
        String userIdRaw = redisTemplate.opsForValue().getAndDelete(TOKEN_PREFIX + tokenHash);
        if (userIdRaw != null) {
            redisTemplate.opsForSet().remove(USER_TOKENS_PREFIX + userIdRaw, tokenHash);
        }
    }

    public void revokeAllForUser(UUID userId) {
        String userSetKey = USER_TOKENS_PREFIX + userId;
        Set<String> hashes = redisTemplate.opsForSet().members(userSetKey);
        if (hashes != null && !hashes.isEmpty()) {
            var tokenKeys = hashes.stream().map(hash -> TOKEN_PREFIX + hash).toList();
            redisTemplate.delete(tokenKeys);
        }
        redisTemplate.delete(userSetKey);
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

package com.stackup.assessment_service.auth.service;

import com.stackup.assessment_service.auth.config.AuthProperties;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String VALID_SECRET = "0123456789abcdef0123456789abcdef";

    @Test
    void constructorRejectsShortSecret() {
        AuthProperties shortSecretProps = properties("too-short", Duration.ofMinutes(15));

        assertThatThrownBy(() -> new JwtService(shortSecretProps))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("32 bytes");
    }

    @Test
    void generateAndParseRoundTripsUserClaims() {
        JwtService jwtService = new JwtService(properties(VALID_SECRET, Duration.ofMinutes(15)));
        UUID userId = UUID.randomUUID();
        User user = new User();
        user.setId(userId);
        user.setEmail("alice@example.com");
        user.setRole(Role.CREATOR);

        String token = jwtService.generateAccessToken(user);
        JwtService.JwtClaims claims = jwtService.parseAccessToken(token);

        assertThat(claims.userId()).isEqualTo(userId);
        assertThat(claims.email()).isEqualTo("alice@example.com");
        assertThat(claims.role()).isEqualTo(Role.CREATOR);
        assertThat(jwtService.accessTokenExpiresInSeconds()).isEqualTo(900L);
    }

    @Test
    void parseRejectsExpiredToken() {
        JwtService jwtService = new JwtService(properties(VALID_SECRET, Duration.ofSeconds(-5)));
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setEmail("expired@example.com");
        user.setRole(Role.CANDIDATE);

        String expiredToken = jwtService.generateAccessToken(user);

        assertThatThrownBy(() -> jwtService.parseAccessToken(expiredToken))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void parseRejectsTokenSignedWithDifferentSecret() {
        JwtService issuer = new JwtService(properties(VALID_SECRET, Duration.ofMinutes(15)));
        JwtService verifier = new JwtService(
                properties("fedcba9876543210fedcba9876543210", Duration.ofMinutes(15)));
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setEmail("alice@example.com");
        user.setRole(Role.CANDIDATE);

        String token = issuer.generateAccessToken(user);

        assertThatThrownBy(() -> verifier.parseAccessToken(token))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void parseRejectsMissingOrInvalidClaims() {
        JwtService jwtService = new JwtService(properties(VALID_SECRET, Duration.ofMinutes(15)));
        SecretKey key = Keys.hmacShaKeyFor(VALID_SECRET.getBytes(StandardCharsets.UTF_8));

        String missingRoleToken = Jwts.builder()
                .subject(UUID.randomUUID().toString())
                .claim("email", "alice@example.com")
                .issuedAt(Date.from(Instant.now()))
                .expiration(Date.from(Instant.now().plusSeconds(60)))
                .signWith(key, Jwts.SIG.HS256)
                .compact();

        String badRoleToken = Jwts.builder()
                .subject(UUID.randomUUID().toString())
                .claim("email", "alice@example.com")
                .claim("role", "SUPERUSER")
                .issuedAt(Date.from(Instant.now()))
                .expiration(Date.from(Instant.now().plusSeconds(60)))
                .signWith(key, Jwts.SIG.HS256)
                .compact();

        assertThatThrownBy(() -> jwtService.parseAccessToken(missingRoleToken))
                .isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> jwtService.parseAccessToken(badRoleToken))
                .isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> jwtService.parseAccessToken("not.a.jwt"))
                .isInstanceOf(JwtException.class);
    }

    private AuthProperties properties(String secret, Duration accessTtl) {
        return new AuthProperties(
                secret,
                accessTtl,
                Duration.ofDays(7),
                "stackup_refresh_token",
                "/api/auth",
                false,
                null);
    }
}

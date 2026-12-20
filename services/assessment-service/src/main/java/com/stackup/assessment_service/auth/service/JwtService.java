package com.stackup.assessment_service.auth.service;

import com.stackup.assessment_service.auth.config.AuthProperties;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtService {

    private static final String CLAIM_EMAIL = "email";
    private static final String CLAIM_ROLE = "role";

    private final SecretKey signingKey;
    private final AuthProperties authProperties;

    public JwtService(AuthProperties authProperties) {
        byte[] keyBytes = authProperties.jwtSecret().getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < 32) {
            throw new IllegalArgumentException("app.auth.jwt-secret must be at least 32 bytes");
        }
        this.signingKey = Keys.hmacShaKeyFor(keyBytes);
        this.authProperties = authProperties;
    }

    public String generateAccessToken(User user) {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(authProperties.accessTokenTtl());

        return Jwts.builder()
                .subject(user.getId().toString())
                .claim(CLAIM_EMAIL, user.getEmail())
                .claim(CLAIM_ROLE, user.getRole().name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();
    }

    public JwtClaims parseAccessToken(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();

        String subject = claims.getSubject();
        String email = claims.get(CLAIM_EMAIL, String.class);
        String roleName = claims.get(CLAIM_ROLE, String.class);

        if (subject == null || email == null || roleName == null) {
            throw new JwtException("Access token is missing required claims");
        }

        try {
            return new JwtClaims(UUID.fromString(subject), email, Role.valueOf(roleName));
        } catch (IllegalArgumentException ex) {
            throw new JwtException("Access token contains invalid claims", ex);
        }
    }

    public long accessTokenExpiresInSeconds() {
        return authProperties.accessTokenTtl().toSeconds();
    }

    public record JwtClaims(UUID userId, String email, Role role) {}
}

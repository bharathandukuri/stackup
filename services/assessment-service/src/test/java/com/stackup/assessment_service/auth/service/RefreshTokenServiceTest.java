package com.stackup.assessment_service.auth.service;

import com.stackup.assessment_service.auth.config.AuthProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @Mock
    private SetOperations<String, String> setOperations;

    private RefreshTokenService refreshTokenService;
    private final Duration refreshTtl = Duration.ofDays(7);

    @BeforeEach
    void setUp() {
        AuthProperties properties = new AuthProperties(
                "0123456789abcdef0123456789abcdef",
                Duration.ofMinutes(15),
                refreshTtl,
                "stackup_refresh_token",
                "/api/auth",
                false,
                null);
        refreshTokenService = new RefreshTokenService(redisTemplate, properties);
    }

    @Test
    void issueStoresSha256HashedTokenInRedisAndTracksUserSet() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(redisTemplate.opsForSet()).thenReturn(setOperations);
        UUID userId = UUID.randomUUID();

        String rawToken = refreshTokenService.issue(userId);

        assertThat(rawToken).isNotBlank();
        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        verify(valueOperations).set(keyCaptor.capture(), eq(userId.toString()), eq(refreshTtl));

        String storedKey = keyCaptor.getValue();
        assertThat(storedKey).startsWith("auth:refresh:");
        String hash = storedKey.substring("auth:refresh:".length());
        assertThat(hash).hasSize(64).isNotEqualTo(rawToken);

        verify(setOperations).add("auth:user-refresh:" + userId, hash);
        verify(redisTemplate).expire("auth:user-refresh:" + userId, refreshTtl);
    }

    @Test
    void consumeIgnoresNullOrBlankTokens() {
        assertThat(refreshTokenService.consume(null)).isEmpty();
        assertThat(refreshTokenService.consume("   ")).isEmpty();

        verifyNoInteractions(redisTemplate);
    }

    @Test
    void consumeAtomicallyDeletesTokenAndReturnsUserId() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(redisTemplate.opsForSet()).thenReturn(setOperations);
        UUID userId = UUID.randomUUID();
        when(valueOperations.getAndDelete(org.mockito.ArgumentMatchers.startsWith("auth:refresh:")))
                .thenReturn(userId.toString());

        Optional<UUID> result = refreshTokenService.consume("some-raw-token");

        assertThat(result).contains(userId);
        verify(setOperations).remove(eq("auth:user-refresh:" + userId), org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void revokeDeletesPresentTokenAndIgnoresBlank() {
        refreshTokenService.revoke("  ");
        verifyNoInteractions(redisTemplate);

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(redisTemplate.opsForSet()).thenReturn(setOperations);
        UUID userId = UUID.randomUUID();
        when(valueOperations.getAndDelete(org.mockito.ArgumentMatchers.startsWith("auth:refresh:")))
                .thenReturn(userId.toString());

        refreshTokenService.revoke("raw-token");

        verify(setOperations).remove(eq("auth:user-refresh:" + userId), org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void revokeAllForUserDeletesTrackedKeysAndSet() {
        when(redisTemplate.opsForSet()).thenReturn(setOperations);
        UUID userId = UUID.randomUUID();
        when(setOperations.members("auth:user-refresh:" + userId))
                .thenReturn(Set.of("h1", "h2"));

        refreshTokenService.revokeAllForUser(userId);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<String>> keysCaptor = ArgumentCaptor.forClass(List.class);
        verify(redisTemplate).delete(keysCaptor.capture());
        assertThat(keysCaptor.getValue())
                .containsExactlyInAnyOrder("auth:refresh:h1", "auth:refresh:h2");
        verify(redisTemplate).delete("auth:user-refresh:" + userId);
    }
}

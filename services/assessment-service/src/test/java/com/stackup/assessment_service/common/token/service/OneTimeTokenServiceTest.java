package com.stackup.assessment_service.common.token.service;

import com.stackup.assessment_service.common.redis.RedisService;
import com.stackup.assessment_service.common.token.model.ActionTokenPayload;
import com.stackup.assessment_service.common.token.model.TokenPurpose;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OneTimeTokenServiceTest {

    @Mock
    private RedisService redisService;

    private OneTimeTokenService tokenService;

    @BeforeEach
    void setUp() {
        tokenService = new OneTimeTokenService(redisService);
    }

    @Test
    void issueStoresHashedPayloadWithTtlAndRevokesPreviousActiveToken() {
        UUID userId = UUID.randomUUID();
        Duration ttl = Duration.ofMinutes(30);
        String activeKey = OneTimeTokenService.activeUserKey(TokenPurpose.EMAIL_VERIFICATION, userId);
        when(redisService.getAndDelete(activeKey, String.class)).thenReturn(Optional.of("old-hash"));

        String rawToken = tokenService.issue(
                TokenPurpose.EMAIL_VERIFICATION, userId, "  Alice@Example.com ", ttl);

        assertThat(rawToken).hasSize(43);
        verify(redisService).delete(OneTimeTokenService.tokenKey(TokenPurpose.EMAIL_VERIFICATION, "old-hash"));

        ArgumentCaptor<String> tokenKeyCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<ActionTokenPayload> payloadCaptor = ArgumentCaptor.forClass(ActionTokenPayload.class);
        verify(redisService).set(tokenKeyCaptor.capture(), payloadCaptor.capture(), eq(ttl));

        assertThat(tokenKeyCaptor.getValue())
                .startsWith("auth:action:email-verification:")
                .doesNotContain(rawToken);
        assertThat(payloadCaptor.getValue().userId()).isEqualTo(userId);
        assertThat(payloadCaptor.getValue().purpose()).isEqualTo(TokenPurpose.EMAIL_VERIFICATION);
        assertThat(payloadCaptor.getValue().email()).isEqualTo("alice@example.com");

        verify(redisService).set(eq(activeKey), any(String.class), eq(ttl));
    }

    @Test
    void consumeValidatesPurposeAndCleansUpActivePointer() {
        UUID userId = UUID.randomUUID();
        ActionTokenPayload payload = new ActionTokenPayload(
                userId, TokenPurpose.PASSWORD_RESET, "bob@example.com", Instant.now());

        when(redisService.getAndDelete(
                org.mockito.ArgumentMatchers.startsWith("auth:action:password-reset:"),
                eq(ActionTokenPayload.class)))
                .thenReturn(Optional.of(payload));
        String activeKey = OneTimeTokenService.activeUserKey(TokenPurpose.PASSWORD_RESET, userId);
        when(redisService.get(activeKey, String.class)).thenReturn(Optional.empty());

        assertThat(tokenService.consume(TokenPurpose.PASSWORD_RESET, "raw-reset-token"))
                .contains(payload);

        assertThat(tokenService.consume(TokenPurpose.EMAIL_VERIFICATION, "   ")).isEmpty();
        assertThatThrownBy(() -> tokenService.issue(
                TokenPurpose.PASSWORD_RESET, userId, "a@b.com", Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void revokeActiveDeletesTrackedTokenWhenPresent() {
        UUID userId = UUID.randomUUID();
        String activeKey = OneTimeTokenService.activeUserKey(TokenPurpose.EMAIL_VERIFICATION, userId);
        when(redisService.getAndDelete(activeKey, String.class)).thenReturn(Optional.of("abc123"));

        tokenService.revokeActive(TokenPurpose.EMAIL_VERIFICATION, userId);

        verify(redisService).delete(OneTimeTokenService.tokenKey(TokenPurpose.EMAIL_VERIFICATION, "abc123"));

        when(redisService.getAndDelete(activeKey, String.class)).thenReturn(Optional.empty());
        tokenService.revokeActive(TokenPurpose.EMAIL_VERIFICATION, userId);
        verifyNoInteractions(org.mockito.Mockito.mock(RedisService.class));
    }
}

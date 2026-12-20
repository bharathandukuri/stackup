package com.stackup.assessment_service.auth.service;

import com.stackup.assessment_service.testsupport.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class RefreshTokenServiceIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private RefreshTokenService refreshTokenService;

    @Test
    void issueStoresHashedTokenWithTtlAndConsumeIsSingleUse() {
        UUID userId = UUID.randomUUID();

        String rawToken = refreshTokenService.issue(userId);

        Set<String> refreshKeys = stringRedisTemplate.keys("auth:refresh:*");
        assertThat(refreshKeys).hasSize(1);
        String key = refreshKeys.iterator().next();
        assertThat(key).doesNotContain(rawToken);
        assertThat(stringRedisTemplate.opsForValue().get(key)).isEqualTo(userId.toString());
        assertThat(stringRedisTemplate.getExpire(key, TimeUnit.SECONDS)).isPositive();

        assertThat(refreshTokenService.consume(rawToken)).contains(userId);
        assertThat(refreshTokenService.consume(rawToken)).isEmpty();
        assertThat(stringRedisTemplate.keys("auth:refresh:*")).isEmpty();
    }

    @Test
    void revokeAllForUserRemovesAllActiveTokensForThatUserOnly() {
        UUID targetUser = UUID.randomUUID();
        UUID otherUser = UUID.randomUUID();

        String targetToken1 = refreshTokenService.issue(targetUser);
        String targetToken2 = refreshTokenService.issue(targetUser);
        String otherToken = refreshTokenService.issue(otherUser);

        refreshTokenService.revokeAllForUser(targetUser);

        assertThat(refreshTokenService.consume(targetToken1)).isEmpty();
        assertThat(refreshTokenService.consume(targetToken2)).isEmpty();
        assertThat(refreshTokenService.consume(otherToken)).contains(otherUser);
    }
}

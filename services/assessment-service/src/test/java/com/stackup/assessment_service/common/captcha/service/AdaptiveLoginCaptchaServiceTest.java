package com.stackup.assessment_service.common.captcha.service;

import com.stackup.assessment_service.common.captcha.config.CaptchaProperties;
import com.stackup.assessment_service.common.ratelimit.resolver.NormalizedLoginEmailKeyResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdaptiveLoginCaptchaServiceTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOps;

    @Test
    void returnsFalseWhenCaptchaGloballyDisabled() {
        CaptchaProperties props = new CaptchaProperties();
        props.setEnabled(false);
        AdaptiveLoginCaptchaService service = new AdaptiveLoginCaptchaService(redisTemplate, props);

        assertThat(service.isCaptchaRequired("1.2.3.4", "alice@example.com")).isFalse();
        assertThat(service.recordFailure("1.2.3.4", "alice@example.com")).isFalse();
        verifyNoInteractions(redisTemplate);
    }

    @Test
    void triggersAfterThresholdReachedByIpOrEmailAndClearsEmailOnSuccess() {
        CaptchaProperties props = enabledProps(true, 3);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        String ipKey = "captcha:login:fail:ip:" + NormalizedLoginEmailKeyResolver.sha256Hex("1.2.3.4");
        String emailKey = "captcha:login:fail:email:"
                + NormalizedLoginEmailKeyResolver.sha256Hex("alice@example.com");

        when(valueOps.increment(ipKey)).thenReturn(1L, 2L, 3L);
        when(valueOps.increment(emailKey)).thenReturn(1L, 2L, 3L);

        AdaptiveLoginCaptchaService service = new AdaptiveLoginCaptchaService(redisTemplate, props);

        assertThat(service.recordFailure("1.2.3.4", "  Alice@Example.COM ")).isFalse();
        verify(redisTemplate).expire(ipKey, Duration.ofMinutes(15));
        verify(redisTemplate).expire(emailKey, Duration.ofMinutes(15));
        assertThat(service.recordFailure("1.2.3.4", "alice@example.com")).isFalse();
        assertThat(service.recordFailure("1.2.3.4", "alice@example.com")).isTrue();

        when(valueOps.get(ipKey)).thenReturn("1");
        when(valueOps.get(emailKey)).thenReturn("3");
        assertThat(service.isCaptchaRequired("1.2.3.4", "alice@example.com")).isTrue();

        service.clearEmailFailures("Alice@Example.COM");
        verify(redisTemplate).delete(emailKey);
    }

    @Test
    void respectsFailClosedSettingDuringRedisOutage() {
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.get(anyString())).thenThrow(new DataAccessResourceFailureException("down"));

        CaptchaProperties failClosedProps = enabledProps(true, 3);
        failClosedProps.setFailClosed(true);
        assertThat(new AdaptiveLoginCaptchaService(redisTemplate, failClosedProps)
                .isCaptchaRequired("1.2.3.4", "alice@example.com")).isTrue();

        CaptchaProperties failOpenProps = enabledProps(true, 3);
        failOpenProps.setFailClosed(false);
        assertThat(new AdaptiveLoginCaptchaService(redisTemplate, failOpenProps)
                .isCaptchaRequired("1.2.3.4", "alice@example.com")).isFalse();
    }

    private CaptchaProperties enabledProps(boolean adaptive, int threshold) {
        CaptchaProperties props = new CaptchaProperties();
        props.setEnabled(true);
        props.setSiteKey("site");
        props.setSecretKey("secret");
        props.getLogin().setAdaptive(adaptive);
        props.getLogin().setFailureThreshold(threshold);
        props.getLogin().setFailureWindow(Duration.ofMinutes(15));
        return props;
    }
}

package com.stackup.assessment_service.common.captcha.web;

import com.stackup.assessment_service.common.captcha.config.CaptchaProperties;
import com.stackup.assessment_service.common.captcha.dto.CaptchaConfigResponse;
import com.stackup.assessment_service.common.ratelimit.annotation.RateLimit;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitAlgorithm;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitFailMode;
import com.stackup.assessment_service.common.ratelimit.resolver.IpKeyResolver;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.temporal.ChronoUnit;

@RestController
@RequestMapping("/auth")
public class CaptchaController {

    private final CaptchaProperties captchaProperties;

    public CaptchaController(CaptchaProperties captchaProperties) {
        this.captchaProperties = captchaProperties;
    }

    @GetMapping("/captcha-config")
    @RateLimit(
            name = "auth-captcha-config",
            algorithm = RateLimitAlgorithm.TOKEN_BUCKET,
            limit = 60,
            window = 1,
            unit = ChronoUnit.MINUTES,
            refillTokens = 60,
            failMode = RateLimitFailMode.FAIL_OPEN,
            keyResolver = IpKeyResolver.class)
    public ResponseEntity<CaptchaConfigResponse> getConfig() {
        boolean enabled = captchaProperties.isEnabled();
        CaptchaConfigResponse body = new CaptchaConfigResponse(
                enabled,
                captchaProperties.getProvider(),
                enabled ? captchaProperties.getSiteKey() : null);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(body);
    }
}

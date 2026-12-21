package com.stackup.assessment_service.common.captcha.dto;

public record CaptchaConfigResponse(
        boolean enabled,
        String provider,
        String siteKey
) {
}

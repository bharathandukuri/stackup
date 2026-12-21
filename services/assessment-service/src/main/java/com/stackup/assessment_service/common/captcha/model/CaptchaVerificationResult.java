package com.stackup.assessment_service.common.captcha.model;

import com.stackup.assessment_service.common.exception.ErrorCode;
import org.springframework.http.HttpStatus;

public record CaptchaVerificationResult(
        boolean allowed,
        HttpStatus rejectionStatus,
        ErrorCode errorCode,
        String message
) {
    public static CaptchaVerificationResult ok() {
        return new CaptchaVerificationResult(true, null, null, null);
    }

    public static CaptchaVerificationResult failed(String message) {
        return new CaptchaVerificationResult(false, HttpStatus.BAD_REQUEST, ErrorCode.CAPTCHA_FAILED, message);
    }

    public static CaptchaVerificationResult unavailable(String message) {
        return new CaptchaVerificationResult(
                false, HttpStatus.SERVICE_UNAVAILABLE, ErrorCode.SERVICE_UNAVAILABLE, message);
    }
}

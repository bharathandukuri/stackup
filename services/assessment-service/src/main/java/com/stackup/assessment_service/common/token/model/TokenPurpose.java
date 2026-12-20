package com.stackup.assessment_service.common.token.model;

/**
 * Supported single-use opaque action token purposes.
 */
public enum TokenPurpose {
    EMAIL_VERIFICATION("email-verification"),
    PASSWORD_RESET("password-reset");

    private final String keySegment;

    TokenPurpose(String keySegment) {
        this.keySegment = keySegment;
    }

    public String keySegment() {
        return keySegment;
    }
}

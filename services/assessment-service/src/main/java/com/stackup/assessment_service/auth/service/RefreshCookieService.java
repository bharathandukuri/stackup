package com.stackup.assessment_service.auth.service;

import com.stackup.assessment_service.auth.config.AuthProperties;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class RefreshCookieService {

    private final AuthProperties authProperties;

    public RefreshCookieService(AuthProperties authProperties) {
        this.authProperties = authProperties;
    }

    public ResponseCookie buildRefreshCookie(String rawToken) {
        return baseCookie(rawToken, authProperties.refreshTokenTtl());
    }

    public ResponseCookie buildClearCookie() {
        return baseCookie("", Duration.ZERO);
    }

    public String cookieName() {
        return authProperties.refreshCookieName();
    }

    private ResponseCookie baseCookie(String value, Duration maxAge) {
        return ResponseCookie.from(authProperties.refreshCookieName(), value)
                .httpOnly(true)
                .secure(authProperties.refreshCookieSecure())
                .sameSite("Strict")
                .path(authProperties.refreshCookiePath())
                .maxAge(maxAge)
                .build();
    }
}

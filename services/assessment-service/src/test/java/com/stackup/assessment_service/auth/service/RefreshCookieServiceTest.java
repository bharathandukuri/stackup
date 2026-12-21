package com.stackup.assessment_service.auth.service;

import com.stackup.assessment_service.auth.config.AuthProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseCookie;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class RefreshCookieServiceTest {

    @Test
    void buildRefreshAndClearCookiesUseConfiguredAttributes() {
        AuthProperties properties = new AuthProperties(
                "0123456789abcdef0123456789abcdef",
                Duration.ofMinutes(15),
                Duration.ofDays(7),
                "stackup_refresh",
                "/api/auth",
                true,
                null);
        RefreshCookieService cookieService = new RefreshCookieService(properties);

        ResponseCookie refreshCookie = cookieService.buildRefreshCookie("secret-refresh");
        assertThat(cookieService.cookieName()).isEqualTo("stackup_refresh");
        assertThat(refreshCookie.getName()).isEqualTo("stackup_refresh");
        assertThat(refreshCookie.getValue()).isEqualTo("secret-refresh");
        assertThat(refreshCookie.isHttpOnly()).isTrue();
        assertThat(refreshCookie.isSecure()).isTrue();
        assertThat(refreshCookie.getSameSite()).isEqualTo("Strict");
        assertThat(refreshCookie.getPath()).isEqualTo("/api/auth");
        assertThat(refreshCookie.getMaxAge()).isEqualTo(Duration.ofDays(7));

        ResponseCookie clearCookie = cookieService.buildClearCookie();
        assertThat(clearCookie.getName()).isEqualTo("stackup_refresh");
        assertThat(clearCookie.getValue()).isEmpty();
        assertThat(clearCookie.isHttpOnly()).isTrue();
        assertThat(clearCookie.isSecure()).isTrue();
        assertThat(clearCookie.getMaxAge()).isEqualTo(Duration.ZERO);
    }
}

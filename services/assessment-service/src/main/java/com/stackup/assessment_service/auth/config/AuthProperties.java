package com.stackup.assessment_service.auth.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Validated
@ConfigurationProperties(prefix = "app.auth")
public record AuthProperties(
        @NotBlank
        @Size(min = 32, message = "app.auth.jwt-secret must be at least 32 characters")
        String jwtSecret,
        @NotNull Duration accessTokenTtl,
        @NotNull Duration refreshTokenTtl,
        @NotBlank String refreshCookieName,
        @NotBlank String refreshCookiePath,
        boolean refreshCookieSecure,
        BootstrapAdmin bootstrapAdmin
) {
    public record BootstrapAdmin(
            String email,
            String password,
            String fullName
    ) {
        public boolean isConfigured() {
            return email != null && !email.isBlank()
                    && password != null && !password.isBlank();
        }
    }
}

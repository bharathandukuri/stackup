package com.stackup.assessment_service.auth.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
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
        @NotNull Duration emailVerificationTtl,
        @NotNull Duration passwordResetTtl,
        @NotBlank String refreshCookieName,
        @NotBlank String refreshCookiePath,
        boolean refreshCookieSecure,
        BootstrapAdmin bootstrapAdmin
) {
    @ConstructorBinding
    public AuthProperties {
    }

    public AuthProperties(
            String jwtSecret,
            Duration accessTokenTtl,
            Duration refreshTokenTtl,
            String refreshCookieName,
            String refreshCookiePath,
            boolean refreshCookieSecure,
            BootstrapAdmin bootstrapAdmin) {
        this(
                jwtSecret,
                accessTokenTtl,
                refreshTokenTtl,
                Duration.ofMinutes(30),
                Duration.ofMinutes(15),
                refreshCookieName,
                refreshCookiePath,
                refreshCookieSecure,
                bootstrapAdmin);
    }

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

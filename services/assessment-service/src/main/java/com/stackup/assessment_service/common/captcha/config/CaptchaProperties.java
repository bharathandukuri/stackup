package com.stackup.assessment_service.common.captcha.config;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Validated
@ConfigurationProperties(prefix = "app.captcha")
public class CaptchaProperties {

    private boolean enabled = false;

    @NotBlank
    private String provider = "turnstile";

    private String siteKey = "";

    private String secretKey = "";

    @NotBlank
    private String verifyUrl = "https://challenges.cloudflare.com/turnstile/v0/siteverify";

    @NotNull
    private Duration timeout = Duration.ofSeconds(3);

    private boolean failClosed = true;

    @AssertTrue(message = "app.captcha.site-key and app.captcha.secret-key are required when app.captcha.enabled=true")
    public boolean isCredentialsConfiguredWhenEnabled() {
        if (!enabled) {
            return true;
        }
        return siteKey != null && !siteKey.isBlank()
                && secretKey != null && !secretKey.isBlank();
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getProvider() {
        return provider;
    }

    public void setProvider(String provider) {
        this.provider = provider;
    }

    public String getSiteKey() {
        return siteKey;
    }

    public void setSiteKey(String siteKey) {
        this.siteKey = siteKey;
    }

    public String getSecretKey() {
        return secretKey;
    }

    public void setSecretKey(String secretKey) {
        this.secretKey = secretKey;
    }

    public String getVerifyUrl() {
        return verifyUrl;
    }

    public void setVerifyUrl(String verifyUrl) {
        this.verifyUrl = verifyUrl;
    }

    public Duration getTimeout() {
        return timeout;
    }

    public void setTimeout(Duration timeout) {
        this.timeout = timeout;
    }

    public boolean isFailClosed() {
        return failClosed;
    }

    public void setFailClosed(boolean failClosed) {
        this.failClosed = failClosed;
    }
}

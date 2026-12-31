package com.stackup.assessment_service.common.token.service;

import com.stackup.assessment_service.common.mail.config.MailProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.Assert;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.UUID;

/**
 * Builds frontend single-use action links anchored to {@code app.mail.base-url}.
 */
@Component
public class ActionLinkBuilder {

    private final MailProperties mailProperties;

    public ActionLinkBuilder(MailProperties mailProperties) {
        this.mailProperties = mailProperties;
    }

    public String dashboardUrl() {
        return UriComponentsBuilder.fromUriString(normalizedBaseUrl())
                .path("/")
                .build()
                .toUriString();
    }

    public String assessmentPreflightUrl(UUID assessmentId) {
        Assert.notNull(assessmentId, "assessmentId must not be null");
        return UriComponentsBuilder.fromUriString(normalizedBaseUrl())
                .path("/attempts/preflight/{assessmentId}")
                .buildAndExpand(assessmentId)
                .toUriString();
    }

    public String emailVerificationUrl(String rawToken) {
        Assert.hasText(rawToken, "Token must not be blank");
        return UriComponentsBuilder.fromUriString(normalizedBaseUrl())
                .path("/verify-email")
                .queryParam("token", rawToken)
                .build()
                .toUriString();
    }

    public String passwordResetUrl(String rawToken) {
        Assert.hasText(rawToken, "Token must not be blank");
        return UriComponentsBuilder.fromUriString(normalizedBaseUrl())
                .path("/reset-password")
                .queryParam("token", rawToken)
                .build()
                .toUriString();
    }

    private String normalizedBaseUrl() {
        return mailProperties.getBaseUrl().trim().replaceAll("/+$", "");
    }
}

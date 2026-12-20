package com.stackup.assessment_service.common.token.service;

import com.stackup.assessment_service.common.mail.config.MailProperties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ActionLinkBuilderTest {

    @Test
    void buildsCleanFrontendLinksWithoutDuplicateSlashes() {
        MailProperties properties = new MailProperties();
        properties.setBaseUrl("https://stackup.example.com///");
        ActionLinkBuilder builder = new ActionLinkBuilder(properties);

        assertThat(builder.dashboardUrl()).isEqualTo("https://stackup.example.com/");
        assertThat(builder.emailVerificationUrl("tok-123"))
                .isEqualTo("https://stackup.example.com/verify-email?token=tok-123");
        assertThat(builder.passwordResetUrl("tok-456"))
                .isEqualTo("https://stackup.example.com/reset-password?token=tok-456");

        assertThatThrownBy(() -> builder.emailVerificationUrl("  "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> builder.passwordResetUrl(null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

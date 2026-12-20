package com.stackup.assessment_service.common.mail.model;

import org.springframework.util.Assert;

import java.util.Map;

/**
 * Typed payload contract for supported email templates.
 */
public sealed interface EmailTemplate
        permits EmailTemplate.WelcomeEmail,
                EmailTemplate.VerifyEmail,
                EmailTemplate.PasswordResetEmail {

    String templateKey();

    String subject();

    Map<String, Object> variables();

    record WelcomeEmail(String fullName, String dashboardUrl) implements EmailTemplate {

        public WelcomeEmail {
            Assert.hasText(fullName, "fullName must not be blank");
            Assert.hasText(dashboardUrl, "dashboardUrl must not be blank");
        }

        @Override
        public String templateKey() {
            return "welcome";
        }

        @Override
        public String subject() {
            return "Welcome to StackUp";
        }

        @Override
        public Map<String, Object> variables() {
            return Map.of(
                    "fullName", fullName.trim(),
                    "dashboardUrl", dashboardUrl.trim());
        }
    }

    record VerifyEmail(
            String fullName,
            String verificationUrl,
            long expiresInMinutes) implements EmailTemplate {

        public VerifyEmail {
            Assert.hasText(fullName, "fullName must not be blank");
            Assert.hasText(verificationUrl, "verificationUrl must not be blank");
            Assert.isTrue(expiresInMinutes > 0, "expiresInMinutes must be positive");
        }

        @Override
        public String templateKey() {
            return "verify-email";
        }

        @Override
        public String subject() {
            return "Verify your StackUp email address";
        }

        @Override
        public Map<String, Object> variables() {
            return Map.of(
                    "fullName", fullName.trim(),
                    "verificationUrl", verificationUrl.trim(),
                    "expiresInMinutes", expiresInMinutes);
        }
    }

    record PasswordResetEmail(
            String fullName,
            String resetUrl,
            long expiresInMinutes) implements EmailTemplate {

        public PasswordResetEmail {
            Assert.hasText(fullName, "fullName must not be blank");
            Assert.hasText(resetUrl, "resetUrl must not be blank");
            Assert.isTrue(expiresInMinutes > 0, "expiresInMinutes must be positive");
        }

        @Override
        public String templateKey() {
            return "password-reset";
        }

        @Override
        public String subject() {
            return "Reset your StackUp password";
        }

        @Override
        public Map<String, Object> variables() {
            return Map.of(
                    "fullName", fullName.trim(),
                    "resetUrl", resetUrl.trim(),
                    "expiresInMinutes", expiresInMinutes);
        }
    }
}

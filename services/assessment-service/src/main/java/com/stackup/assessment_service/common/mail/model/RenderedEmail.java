package com.stackup.assessment_service.common.mail.model;

/**
 * Rendered multipart email content ready for SMTP transmission.
 */
public record RenderedEmail(
        String subject,
        String htmlBody,
        String textBody
) {
}

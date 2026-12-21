package com.stackup.assessment_service.common.mail.service;

import com.stackup.assessment_service.common.mail.config.MailProperties;
import com.stackup.assessment_service.common.mail.model.EmailTemplate;
import com.stackup.assessment_service.common.mail.model.RenderedEmail;
import org.springframework.stereotype.Service;
import org.springframework.util.Assert;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

import java.time.Year;
import java.time.ZoneOffset;
import java.util.Locale;

/**
 * Renders HTML and plain-text email bodies via Thymeleaf and validates mail header values.
 */
@Service
public class EmailTemplateRenderer {

    public static final String INLINE_LOGO_CONTENT_ID = "stackup-logo";

    private final TemplateEngine templateEngine;
    private final MailProperties mailProperties;

    public EmailTemplateRenderer(TemplateEngine templateEngine, MailProperties mailProperties) {
        this.templateEngine = templateEngine;
        this.mailProperties = mailProperties;
    }

    public RenderedEmail render(EmailTemplate template) {
        return render(template, "cid:" + INLINE_LOGO_CONTENT_ID);
    }

    public RenderedEmail render(EmailTemplate template, String logoUrl) {
        Assert.notNull(template, "Email template must not be null");
        Assert.hasText(logoUrl, "logoUrl must not be blank");
        String subject = sanitizeHeader(template.subject(), "subject");

        Context context = new Context(Locale.ROOT);
        context.setVariable("appName", "StackUp");
        context.setVariable("baseUrl", mailProperties.getBaseUrl());
        context.setVariable("logoUrl", logoUrl);
        context.setVariable("currentYear", Year.now(ZoneOffset.UTC).getValue());
        context.setVariables(template.variables());

        String htmlBody = templateEngine.process("mail/html/" + template.templateKey(), context);
        String textBody = templateEngine.process("mail/text/" + template.templateKey(), context);
        return new RenderedEmail(subject, htmlBody, textBody);
    }

    public static String sanitizeHeader(String value, String fieldName) {
        Assert.hasText(value, fieldName + " must not be blank");
        if (value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0) {
            throw new IllegalArgumentException(fieldName + " must not contain CR or LF characters");
        }
        return value.trim();
    }
}

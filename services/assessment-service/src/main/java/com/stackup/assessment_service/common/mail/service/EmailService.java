package com.stackup.assessment_service.common.mail.service;

import com.stackup.assessment_service.common.mail.config.MailProperties;
import com.stackup.assessment_service.common.mail.model.EmailTemplate;
import com.stackup.assessment_service.common.mail.model.RenderedEmail;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.MailException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;

/**
 * Renders and dispatches multipart HTML + plain-text emails over SMTP with bounded retries
 * and Micrometer counters.
 */
@Service
public class EmailService {

    public static final String METRIC_SENT = "mail.emails.sent";
    public static final String METRIC_FAILED = "mail.emails.failed";
    public static final String METRIC_SKIPPED = "mail.emails.skipped";

    private static final Logger log = LoggerFactory.getLogger(EmailService.class);
    private static final ClassPathResource LOGO_RESOURCE = new ClassPathResource("mail/stackup-logo.png");

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final MailProperties mailProperties;
    private final EmailTemplateRenderer templateRenderer;
    private final MeterRegistry meterRegistry;

    public EmailService(
            ObjectProvider<JavaMailSender> mailSenderProvider,
            MailProperties mailProperties,
            EmailTemplateRenderer templateRenderer,
            ObjectProvider<MeterRegistry> meterRegistryProvider) {
        this.mailSenderProvider = mailSenderProvider;
        this.mailProperties = mailProperties;
        this.templateRenderer = templateRenderer;
        this.meterRegistry = meterRegistryProvider.getIfAvailable();
    }

    public void send(String recipient, EmailTemplate template) {
        String cleanRecipient = EmailTemplateRenderer.sanitizeHeader(recipient, "recipient");
        Assert.notNull(template, "Email template must not be null");
        String templateKey = template.templateKey();

        if (!mailProperties.isEnabled()) {
            log.debug("Mail delivery disabled; skipping '{}' email to {}", templateKey, cleanRecipient);
            incrementSkipped(templateKey, "disabled");
            return;
        }

        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null) {
            log.warn("No JavaMailSender bean configured; skipping '{}' email to {}", templateKey, cleanRecipient);
            incrementSkipped(templateKey, "no_sender");
            return;
        }

        RenderedEmail rendered = templateRenderer.render(template);
        MimeMessage message = buildMimeMessage(mailSender, cleanRecipient, rendered);

        int maxAttempts = Math.max(1, mailProperties.getMaxAttempts());
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                mailSender.send(message);
                incrementCounter(METRIC_SENT, templateKey);
                return;
            } catch (MailException ex) {
                if (attempt == maxAttempts) {
                    incrementCounter(METRIC_FAILED, templateKey);
                    log.error("Failed to send '{}' email after {} attempts: {}",
                            templateKey, maxAttempts, ex.getMessage());
                    throw ex;
                }
                log.warn("Attempt {}/{} failed sending '{}' email ({}); retrying",
                        attempt, maxAttempts, templateKey, ex.getMessage());
                sleepBeforeRetry();
            }
        }
    }

    /**
     * Performs a single strict SMTP delivery attempt without sleeping retries, throwing
     * {@link MailException} if mail delivery is disabled, unconfigured, or fails at SMTP transport.
     * Used by outbox workers that manage persisted retries and exponential backoff themselves.
     */
    public void sendOnceStrict(String recipient, EmailTemplate template) {
        String cleanRecipient = EmailTemplateRenderer.sanitizeHeader(recipient, "recipient");
        Assert.notNull(template, "Email template must not be null");
        String templateKey = template.templateKey();

        if (!mailProperties.isEnabled()) {
            incrementSkipped(templateKey, "disabled");
            throw new MailSendException("Mail delivery is disabled");
        }

        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null) {
            incrementSkipped(templateKey, "no_sender");
            throw new MailSendException("No JavaMailSender bean configured");
        }

        RenderedEmail rendered = templateRenderer.render(template);
        MimeMessage message = buildMimeMessage(mailSender, cleanRecipient, rendered);
        try {
            mailSender.send(message);
            incrementCounter(METRIC_SENT, templateKey);
        } catch (MailException ex) {
            incrementCounter(METRIC_FAILED, templateKey);
            throw ex;
        }
    }

    private MimeMessage buildMimeMessage(
            JavaMailSender mailSender,
            String recipient,
            RenderedEmail rendered) {
        String fromAddress = EmailTemplateRenderer.sanitizeHeader(mailProperties.getFromAddress(), "fromAddress");
        String fromName = EmailTemplateRenderer.sanitizeHeader(mailProperties.getFromName(), "fromName");

        MimeMessage mimeMessage = mailSender.createMimeMessage();
        try {
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, StandardCharsets.UTF_8.name());
            helper.setFrom(new InternetAddress(fromAddress, fromName, StandardCharsets.UTF_8.name()));
            if (StringUtils.hasText(mailProperties.getReplyTo())) {
                helper.setReplyTo(EmailTemplateRenderer.sanitizeHeader(mailProperties.getReplyTo(), "replyTo"));
            }
            helper.setTo(recipient);
            helper.setSubject(rendered.subject());
            helper.setText(rendered.textBody(), rendered.htmlBody());
            if (LOGO_RESOURCE.exists()) {
                helper.addInline(EmailTemplateRenderer.INLINE_LOGO_CONTENT_ID, LOGO_RESOURCE, "image/png");
            }
            return mimeMessage;
        } catch (MessagingException | UnsupportedEncodingException ex) {
            throw new MailSendException("Failed to build email message", ex);
        }
    }

    private void sleepBeforeRetry() {
        long delayMs = mailProperties.getRetryDelay().toMillis();
        if (delayMs <= 0) {
            return;
        }
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new MailSendException("Interrupted while waiting to retry email delivery", ex);
        }
    }

    private void incrementCounter(String metricName, String templateKey) {
        if (meterRegistry == null) {
            return;
        }
        meterRegistry.counter(metricName, "template", templateKey).increment();
    }

    private void incrementSkipped(String templateKey, String reason) {
        if (meterRegistry == null) {
            return;
        }
        meterRegistry.counter(METRIC_SKIPPED, "template", templateKey, "reason", reason).increment();
    }
}

package com.stackup.assessment_service.common.mail.service;

import com.stackup.assessment_service.common.mail.config.MailProperties;
import com.stackup.assessment_service.common.mail.model.EmailTemplate;
import com.stackup.assessment_service.common.mail.model.RenderedEmail;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmailServiceTest {

    @Mock
    private JavaMailSender mailSender;

    @Mock
    private EmailTemplateRenderer templateRenderer;

    private MailProperties properties;
    private SimpleMeterRegistry meterRegistry;
    private ObjectProvider<JavaMailSender> mailSenderProvider;
    private EmailService emailService;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        properties = new MailProperties();
        properties.setEnabled(true);
        properties.setFromAddress("no-reply@stackup.local");
        properties.setFromName("StackUp");
        properties.setReplyTo("support@stackup.local");
        properties.setMaxAttempts(3);
        properties.setRetryDelay(Duration.ZERO);

        meterRegistry = new SimpleMeterRegistry();
        mailSenderProvider = mock(ObjectProvider.class);
        ObjectProvider<MeterRegistry> meterProvider = mock(ObjectProvider.class);
        when(meterProvider.getIfAvailable()).thenReturn(meterRegistry);

        emailService = new EmailService(mailSenderProvider, properties, templateRenderer, meterProvider);
    }

    @Test
    void skipsWhenMailDisabledOrSenderMissing() {
        properties.setEnabled(false);
        EmailTemplate template = new EmailTemplate.WelcomeEmail("Alice", "https://stackup.local/");

        emailService.send("alice@example.com", template);
        assertThat(meterRegistry.counter(
                EmailService.METRIC_SKIPPED, "template", "welcome", "reason", "disabled").count()).isEqualTo(1.0);

        properties.setEnabled(true);
        when(mailSenderProvider.getIfAvailable()).thenReturn(null);

        emailService.send("alice@example.com", template);
        assertThat(meterRegistry.counter(
                EmailService.METRIC_SKIPPED, "template", "welcome", "reason", "no_sender").count()).isEqualTo(1.0);
        verifyNoInteractions(templateRenderer, mailSender);
    }

    @Test
    void sendsMultipartMimeMessageAndRetriesTransientFailures() throws Exception {
        EmailTemplate template = new EmailTemplate.WelcomeEmail("Alice", "https://stackup.local/");
        RenderedEmail rendered = new RenderedEmail("Welcome to StackUp", "<p>Hi Alice</p>", "Hi Alice");
        MimeMessage mimeMessage = new MimeMessage((Session) null);

        when(mailSenderProvider.getIfAvailable()).thenReturn(mailSender);
        when(templateRenderer.render(template)).thenReturn(rendered);
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage);
        doThrow(new MailSendException("Temporary SMTP error"))
                .doNothing()
                .when(mailSender)
                .send(any(MimeMessage.class));

        emailService.send("alice@example.com", template);

        verify(mailSender, times(2)).send(mimeMessage);
        assertThat(mimeMessage.getSubject()).isEqualTo("Welcome to StackUp");
        assertThat(mimeMessage.getFrom()[0].toString()).contains("no-reply@stackup.local");
        assertThat(mimeMessage.getReplyTo()[0].toString()).contains("support@stackup.local");
        assertThat(meterRegistry.counter(EmailService.METRIC_SENT, "template", "welcome").count()).isEqualTo(1.0);
    }

    @Test
    void recordsFailureAndRethrowsWhenRetriesExhaustedOrInvalidRecipient() {
        EmailTemplate template = new EmailTemplate.WelcomeEmail("Alice", "https://stackup.local/");
        RenderedEmail rendered = new RenderedEmail("Welcome to StackUp", "<p>Hi Alice</p>", "Hi Alice");
        MimeMessage mimeMessage = new MimeMessage((Session) null);

        when(mailSenderProvider.getIfAvailable()).thenReturn(mailSender);
        when(templateRenderer.render(template)).thenReturn(rendered);
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage);
        doThrow(new MailSendException("SMTP unreachable")).when(mailSender).send(any(MimeMessage.class));

        assertThatThrownBy(() -> emailService.send("alice@example.com", template))
                .isInstanceOf(MailSendException.class);
        verify(mailSender, times(3)).send(mimeMessage);
        assertThat(meterRegistry.counter(EmailService.METRIC_FAILED, "template", "welcome").count()).isEqualTo(1.0);

        assertThatThrownBy(() -> emailService.send("evil@example.com\r\nBcc: x@y.com", template))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void sendOnceStrictThrowsWhenDisabledOrOnSingleSmtpFailureWithoutInternalRetry() {
        EmailTemplate template = new EmailTemplate.AssessmentInvitationEmail(
                "Quiz 1", 30, "Open now", "https://stackup.local/attempts/preflight/1");

        properties.setEnabled(false);
        assertThatThrownBy(() -> emailService.sendOnceStrict("cand@example.com", template))
                .isInstanceOf(MailSendException.class)
                .hasMessageContaining("disabled");

        properties.setEnabled(true);
        RenderedEmail rendered = new RenderedEmail("Invitation: Quiz 1", "<p>Hi</p>", "Hi");
        MimeMessage mimeMessage = new MimeMessage((Session) null);
        when(mailSenderProvider.getIfAvailable()).thenReturn(mailSender);
        when(templateRenderer.render(template)).thenReturn(rendered);
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage);
        doThrow(new MailSendException("Connection reset")).doNothing()
                .when(mailSender).send(any(MimeMessage.class));

        assertThatThrownBy(() -> emailService.sendOnceStrict("cand@example.com", template))
                .isInstanceOf(MailSendException.class);
        verify(mailSender, times(1)).send(mimeMessage);

        emailService.sendOnceStrict("cand@example.com", template);
        verify(mailSender, times(2)).send(mimeMessage);
    }
}

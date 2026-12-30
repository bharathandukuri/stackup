package com.stackup.assessment_service.common.mail.web;

import com.stackup.assessment_service.common.exception.ResourceNotFoundException;
import com.stackup.assessment_service.common.mail.config.MailProperties;
import com.stackup.assessment_service.common.mail.config.MailTemplateConfig;
import com.stackup.assessment_service.common.mail.model.EmailTemplate;
import com.stackup.assessment_service.common.mail.service.EmailService;
import com.stackup.assessment_service.common.mail.service.EmailTemplateRenderer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;
import org.thymeleaf.spring6.SpringTemplateEngine;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class DevMailPreviewControllerTest {

    @Mock
    private EmailService emailService;

    private DevMailPreviewController controller;

    @BeforeEach
    void setUp() {
        MailTemplateConfig templateConfig = new MailTemplateConfig(false);
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addTemplateResolver(templateConfig.mailHtmlTemplateResolver());
        engine.addTemplateResolver(templateConfig.mailTextTemplateResolver());

        MailProperties properties = new MailProperties();
        properties.setBaseUrl("http://localhost:5173/");
        EmailTemplateRenderer renderer = new EmailTemplateRenderer(engine, properties);
        controller = new DevMailPreviewController(renderer, emailService, properties);
    }

    @Test
    void rendersIndexHtmlPlainTextAndDispatchesSampleEmail() {
        ResponseEntity<String> index = controller.index();
        assertThat(index.getBody())
                .contains("/dev/mail/welcome")
                .contains("/dev/mail/verify-email")
                .contains("/dev/mail/password-reset")
                .contains("/dev/mail/assessment-invitation");

        ResponseEntity<String> html = controller.previewHtml("welcome", "Grace");
        assertThat(html.getBody())
                .contains("Welcome, <span>Grace</span>!")
                .contains("/dev/mail/logo.png")
                .contains("http://localhost:5173/");

        assertThat(controller.logo().getBody().exists()).isTrue();

        ResponseEntity<String> text = controller.previewText("verify-email", "Grace");
        assertThat(text.getBody())
                .contains("Hi Grace,")
                .contains("http://localhost:5173/verify-email?token=dev-preview-token");

        ResponseEntity<Map<String, String>> sent = controller.sendSample(
                "password-reset", "dev@example.com", "Grace");
        assertThat(sent.getBody())
                .containsEntry("status", "sent")
                .containsEntry("template", "password-reset")
                .containsEntry("recipient", "dev@example.com");
        verify(emailService).send(eq("dev@example.com"), any(EmailTemplate.PasswordResetEmail.class));
    }

    @Test
    void throwsNotFoundForUnknownTemplate() {
        assertThatThrownBy(() -> controller.previewHtml("unknown", "Ada"))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}

package com.stackup.assessment_service.common.mail.service;

import com.stackup.assessment_service.common.mail.config.MailProperties;
import com.stackup.assessment_service.common.mail.config.MailTemplateConfig;
import com.stackup.assessment_service.common.mail.model.EmailTemplate;
import com.stackup.assessment_service.common.mail.model.RenderedEmail;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.thymeleaf.spring6.SpringTemplateEngine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EmailTemplateRendererTest {

    private EmailTemplateRenderer renderer;

    @BeforeEach
    void setUp() {
        MailTemplateConfig templateConfig = new MailTemplateConfig(true);
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addTemplateResolver(templateConfig.mailHtmlTemplateResolver());
        engine.addTemplateResolver(templateConfig.mailTextTemplateResolver());

        MailProperties properties = new MailProperties();
        properties.setBaseUrl("https://stackup.example.com");
        renderer = new EmailTemplateRenderer(engine, properties);
    }

    @Test
    void rendersWelcomeVerifyAndPasswordResetTemplatesWithHtmlAndPlainText() {
        RenderedEmail welcome = renderer.render(
                new EmailTemplate.WelcomeEmail("Ada Lovelace", "https://stackup.example.com/"));
        assertThat(welcome.subject()).isEqualTo("Welcome to StackUp");
        assertThat(welcome.htmlBody())
                .contains("Ada Lovelace")
                .contains("https://stackup.example.com/")
                .contains("cid:stackup-logo")
                .contains("Open Dashboard");
        assertThat(welcome.textBody())
                .contains("Welcome, Ada Lovelace!")
                .contains("https://stackup.example.com/")
                .doesNotContain("<html");

        RenderedEmail verify = renderer.render(
                new EmailTemplate.VerifyEmail("Grace Hopper", "https://stackup.example.com/verify?t=abc", 30));
        assertThat(verify.subject()).isEqualTo("Verify your StackUp email address");
        assertThat(verify.htmlBody())
                .contains("Grace Hopper")
                .contains("https://stackup.example.com/verify?t=abc")
                .contains("30");
        assertThat(verify.textBody())
                .contains("Grace Hopper")
                .contains("30 minutes");

        RenderedEmail reset = renderer.render(
                new EmailTemplate.PasswordResetEmail("Linus", "https://stackup.example.com/reset?t=xyz", 15));
        assertThat(reset.subject()).isEqualTo("Reset your StackUp password");
        assertThat(reset.htmlBody())
                .contains("Reset your password")
                .contains("https://stackup.example.com/reset?t=xyz")
                .contains("15");
        assertThat(reset.textBody())
                .contains("https://stackup.example.com/reset?t=xyz")
                .contains("15 minutes");
    }

    @Test
    void escapesHtmlInUserFieldsWhileKeepingPlainTextUnmangled() {
        String maliciousName = "<script>alert('xss')</script> & O'Connor";
        RenderedEmail rendered = renderer.render(
                new EmailTemplate.WelcomeEmail(maliciousName, "https://stackup.example.com/"));

        assertThat(rendered.htmlBody())
                .doesNotContain("<script>")
                .contains("&lt;script&gt;alert(&#39;xss&#39;)&lt;/script&gt; &amp; O&#39;Connor");
        assertThat(rendered.textBody())
                .contains(maliciousName);
    }

    @Test
    void sanitizeHeaderRejectsBlankAndCrLfCharacters() {
        assertThat(EmailTemplateRenderer.sanitizeHeader("  hello@example.com ", "recipient"))
                .isEqualTo("hello@example.com");

        assertThatThrownBy(() -> EmailTemplateRenderer.sanitizeHeader("   ", "recipient"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> EmailTemplateRenderer.sanitizeHeader("a@b.com\r\nBcc: evil@x.com", "recipient"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> EmailTemplateRenderer.sanitizeHeader("Subject\nHeader", "subject"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

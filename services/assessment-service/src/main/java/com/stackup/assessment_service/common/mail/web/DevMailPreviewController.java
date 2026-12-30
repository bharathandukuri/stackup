package com.stackup.assessment_service.common.mail.web;

import com.stackup.assessment_service.common.exception.ResourceNotFoundException;
import com.stackup.assessment_service.common.mail.config.MailProperties;
import com.stackup.assessment_service.common.mail.model.EmailTemplate;
import com.stackup.assessment_service.common.mail.service.EmailService;
import com.stackup.assessment_service.common.mail.service.EmailTemplateRenderer;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Local development-only controller for previewing rendered HTML/plain-text email templates
 * and sending test emails to Mailpit. Never registered in {@code prod} or {@code test} profiles.
 */
@Profile("dev")
@RestController
@RequestMapping("/dev/mail")
public class DevMailPreviewController {

    private final EmailTemplateRenderer renderer;
    private final EmailService emailService;
    private final MailProperties mailProperties;

    public DevMailPreviewController(
            EmailTemplateRenderer renderer,
            EmailService emailService,
            MailProperties mailProperties) {
        this.renderer = renderer;
        this.emailService = emailService;
        this.mailProperties = mailProperties;
    }

    @GetMapping(produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> index() {
        String html = """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="UTF-8" />
                  <title>StackUp Email Template Previews</title>
                  <style>
                    body { font-family: system-ui, sans-serif; max-width: 640px; margin: 40px auto; padding: 0 16px; color: #0f172a; }
                    h1 { font-size: 20px; }
                    li { margin: 12px 0; }
                    a { color: #db2777; text-decoration: none; margin-right: 12px; }
                    a:hover { text-decoration: underline; }
                    button { background: #db2777; color: #fff; border: 0; border-radius: 6px; padding: 5px 10px; cursor: pointer; }
                    form { display: inline; }
                  </style>
                </head>
                <body>
                  <h1>StackUp Email Templates (dev)</h1>
                  <ul>
                    <li>
                      <strong>welcome</strong>:
                      <a href="/dev/mail/welcome">HTML</a>
                      <a href="/dev/mail/welcome/text">Plain Text</a>
                      <form method="post" action="/dev/mail/welcome/send"><button type="submit">Send to Mailpit</button></form>
                    </li>
                    <li>
                      <strong>verify-email</strong>:
                      <a href="/dev/mail/verify-email">HTML</a>
                      <a href="/dev/mail/verify-email/text">Plain Text</a>
                      <form method="post" action="/dev/mail/verify-email/send"><button type="submit">Send to Mailpit</button></form>
                    </li>
                    <li>
                      <strong>password-reset</strong>:
                      <a href="/dev/mail/password-reset">HTML</a>
                      <a href="/dev/mail/password-reset/text">Plain Text</a>
                      <form method="post" action="/dev/mail/password-reset/send"><button type="submit">Send to Mailpit</button></form>
                    </li>
                    <li>
                      <strong>assessment-invitation</strong>:
                      <a href="/dev/mail/assessment-invitation">HTML</a>
                      <a href="/dev/mail/assessment-invitation/text">Plain Text</a>
                      <form method="post" action="/dev/mail/assessment-invitation/send"><button type="submit">Send to Mailpit</button></form>
                    </li>
                  </ul>
                  <p style="font-size:13px;color:#64748b;">Mailpit UI: <a href="http://localhost:8025" target="_blank">http://localhost:8025</a></p>
                </body>
                </html>
                """;
        return ResponseEntity.ok().contentType(MediaType.TEXT_HTML).body(html);
    }

    @GetMapping(value = "/logo.png", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<Resource> logo() {
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .body(new ClassPathResource("mail/stackup-logo.png"));
    }

    @GetMapping(value = "/{template}", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> previewHtml(
            @PathVariable String template,
            @RequestParam(defaultValue = "Ada Lovelace") String name) {
        String html = renderer.render(sampleTemplate(template, name), "/dev/mail/logo.png").htmlBody();
        return ResponseEntity.ok().contentType(MediaType.TEXT_HTML).body(html);
    }

    @GetMapping(value = "/{template}/text", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> previewText(
            @PathVariable String template,
            @RequestParam(defaultValue = "Ada Lovelace") String name) {
        String text = renderer.render(sampleTemplate(template, name)).textBody();
        return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body(text);
    }

    @PostMapping("/{template}/send")
    public ResponseEntity<Map<String, String>> sendSample(
            @PathVariable String template,
            @RequestParam(defaultValue = "preview@stackup.local") String to,
            @RequestParam(defaultValue = "Ada Lovelace") String name) {
        EmailTemplate emailTemplate = sampleTemplate(template, name);
        emailService.send(to, emailTemplate);
        return ResponseEntity.ok(Map.of(
                "status", "sent",
                "template", emailTemplate.templateKey(),
                "recipient", to));
    }

    private EmailTemplate sampleTemplate(String template, String name) {
        String baseUrl = mailProperties.getBaseUrl().replaceAll("/+$", "");
        return switch (template) {
            case "welcome" -> new EmailTemplate.WelcomeEmail(name, baseUrl + "/");
            case "verify-email" -> new EmailTemplate.VerifyEmail(
                    name,
                    baseUrl + "/verify-email?token=dev-preview-token",
                    30);
            case "password-reset" -> new EmailTemplate.PasswordResetEmail(
                    name,
                    baseUrl + "/reset-password?token=dev-preview-token",
                    15);
            case "assessment-invitation" -> new EmailTemplate.AssessmentInvitationEmail(
                    "Algorithms Assessment",
                    45,
                    "2026-12-31 09:00 UTC – 2026-12-31 18:00 UTC",
                    baseUrl + "/attempts/preflight/00000000-0000-0000-0000-000000000001");
            default -> throw new ResourceNotFoundException("Unknown email template: " + template);
        };
    }
}

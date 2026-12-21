package com.stackup.assessment_service.common.mail.service;

import com.stackup.assessment_service.common.mail.event.SendEmailEvent;
import com.stackup.assessment_service.common.mail.model.EmailTemplate;
import com.stackup.assessment_service.testsupport.AbstractIntegrationTest;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Import(MailServiceIntegrationTest.TxPublisherConfig.class)
class MailServiceIntegrationTest extends AbstractIntegrationTest {

    @SuppressWarnings("resource")
    private static final GenericContainer<?> MAILPIT = new GenericContainer<>(
            DockerImageName.parse("ghcr.io/axllent/mailpit:v1.35.1"))
            .withExposedPorts(1025, 8025)
            .waitingFor(Wait.forListeningPorts(1025, 8025));

    static {
        MAILPIT.start();
        if ("true".equalsIgnoreCase(System.getenv("TESTCONTAINERS_RYUK_DISABLED"))
                && !Boolean.getBoolean("testcontainers.reuse.enable")) {
            Runtime.getRuntime().addShutdownHook(new Thread(MAILPIT::close, "mailpit-cleanup"));
        }
    }

    @DynamicPropertySource
    static void configureMailProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.mail.host", MAILPIT::getHost);
        registry.add("spring.mail.port", () -> MAILPIT.getMappedPort(1025));
        registry.add("app.mail.enabled", () -> "true");
        registry.add("app.mail.reply-to", () -> "support@stackup.local");
        registry.add("app.mail.base-url", () -> "https://stackup.example.com");
    }

    @Autowired
    private EmailService emailService;

    @Autowired
    private TxPublisher txPublisher;

    @Autowired
    private MeterRegistry meterRegistry;

    @Autowired
    private ObjectMapper objectMapper;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @BeforeEach
    void clearMailpitInbox() throws Exception {
        HttpRequest deleteReq = HttpRequest.newBuilder()
                .uri(URI.create(mailpitApiBase() + "/api/v1/messages"))
                .DELETE()
                .build();
        httpClient.send(deleteReq, HttpResponse.BodyHandlers.discarding());
    }

    @Test
    void sendsMultipartHtmlAndTextEmailToMailpitOverSmtp() throws Exception {
        emailService.send(
                "alice@example.com",
                new EmailTemplate.VerifyEmail(
                        "Alice <Smith>",
                        "https://stackup.example.com/verify?token=tok123",
                        30));

        JsonNode summary = waitForMessageCount(1);
        String messageId = summary.get("messages").get(0).get("ID").asString();
        JsonNode detail = fetchMessageDetail(messageId);

        assertThat(detail.get("Subject").asString()).isEqualTo("Verify your StackUp email address");
        assertThat(detail.get("From").get("Address").asString()).isEqualTo("no-reply@stackup.local");
        assertThat(detail.get("From").get("Name").asString()).isEqualTo("StackUp");
        assertThat(detail.get("To").get(0).get("Address").asString()).isEqualTo("alice@example.com");
        assertThat(detail.get("ReplyTo").get(0).get("Address").asString()).isEqualTo("support@stackup.local");

        assertThat(detail.get("HTML").asString())
                .contains("Alice &lt;Smith&gt;")
                .contains("https://stackup.example.com/verify?token=tok123")
                .contains("30");
        assertThat(detail.get("Inline").size()).isGreaterThanOrEqualTo(1);
        assertThat(detail.get("Inline").get(0).get("ContentID").asString())
                .isEqualTo("stackup-logo");
        assertThat(detail.get("Text").asString())
                .contains("Alice <Smith>")
                .contains("https://stackup.example.com/verify?token=tok123")
                .contains("30 minutes");

        assertThat(meterRegistry.counter(EmailService.METRIC_SENT, "template", "verify-email").count())
                .isGreaterThanOrEqualTo(1.0);
    }

    @Test
    void transactionalEventSendsOnlyAfterCommitAndSkipsOnRollback() throws Exception {
        assertThatThrownBy(() -> txPublisher.publishAndRollback(
                "rolledback@example.com",
                new EmailTemplate.PasswordResetEmail("Bob", "https://stackup.example.com/reset?t=1", 15)))
                .isInstanceOf(IllegalStateException.class);

        Thread.sleep(250);
        assertThat(fetchMessagesSummary().get("messages_count").asInt()).isZero();

        txPublisher.publishAndCommit(
                "committed@example.com",
                new EmailTemplate.WelcomeEmail("Carol", "https://stackup.example.com/"));

        JsonNode summary = waitForMessageCount(1);
        assertThat(summary.get("messages").get(0).get("To").get(0).get("Address").asString())
                .isEqualTo("committed@example.com");
    }

    private JsonNode waitForMessageCount(int expectedCount) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        JsonNode latest;
        do {
            latest = fetchMessagesSummary();
            if (latest.get("messages_count").asInt() >= expectedCount) {
                return latest;
            }
            Thread.sleep(100);
        } while (System.nanoTime() < deadline);
        return latest;
    }

    private JsonNode fetchMessagesSummary() throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(mailpitApiBase() + "/api/v1/messages"))
                .GET()
                .build();
        HttpResponse<String> res = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
        assertThat(res.statusCode()).isEqualTo(200);
        return objectMapper.readTree(res.body());
    }

    private JsonNode fetchMessageDetail(String messageId) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(mailpitApiBase() + "/api/v1/message/" + messageId))
                .GET()
                .build();
        HttpResponse<String> res = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
        assertThat(res.statusCode()).isEqualTo(200);
        return objectMapper.readTree(res.body());
    }

    private static String mailpitApiBase() {
        return "http://" + MAILPIT.getHost() + ":" + MAILPIT.getMappedPort(8025);
    }

    @TestConfiguration
    static class TxPublisherConfig {

        @Bean
        TxPublisher txPublisher(ApplicationEventPublisher publisher) {
            return new TxPublisher(publisher);
        }
    }

    static class TxPublisher {

        private final ApplicationEventPublisher publisher;

        TxPublisher(ApplicationEventPublisher publisher) {
            this.publisher = publisher;
        }

        @Transactional
        public void publishAndCommit(String recipient, EmailTemplate template) {
            publisher.publishEvent(new SendEmailEvent(recipient, template));
        }

        @Transactional
        public void publishAndRollback(String recipient, EmailTemplate template) {
            publisher.publishEvent(new SendEmailEvent(recipient, template));
            throw new IllegalStateException("Simulated transaction rollback");
        }
    }
}

package com.stackup.assessment_service.auth;

import com.stackup.assessment_service.testsupport.AbstractIntegrationTest;
import com.stackup.assessment_service.user.model.User;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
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
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthVerificationAndPasswordResetIntegrationTest extends AbstractIntegrationTest {

    private static final Pattern TOKEN_PATTERN = Pattern.compile("token=([A-Za-z0-9_-]+)");

    @SuppressWarnings("resource")
    private static final GenericContainer<?> MAILPIT = new GenericContainer<>(
            DockerImageName.parse("ghcr.io/axllent/mailpit:v1.35.1"))
            .withExposedPorts(1025, 8025)
            .waitingFor(Wait.forListeningPorts(1025, 8025));

    static {
        MAILPIT.start();
        if ("true".equalsIgnoreCase(System.getenv("TESTCONTAINERS_RYUK_DISABLED"))
                && !Boolean.getBoolean("testcontainers.reuse.enable")) {
            Runtime.getRuntime().addShutdownHook(new Thread(MAILPIT::close, "auth-mailpit-cleanup"));
        }
    }

    @DynamicPropertySource
    static void configureMail(DynamicPropertyRegistry registry) {
        registry.add("spring.mail.host", MAILPIT::getHost);
        registry.add("spring.mail.port", () -> MAILPIT.getMappedPort(1025));
        registry.add("app.mail.enabled", () -> "true");
        registry.add("app.mail.base-url", () -> "https://stackup.example.com");
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @BeforeEach
    void clearMailpit() throws Exception {
        HttpRequest deleteReq = HttpRequest.newBuilder()
                .uri(URI.create(mailpitApiBase() + "/api/v1/messages"))
                .DELETE()
                .build();
        httpClient.send(deleteReq, HttpResponse.BodyHandlers.discarding());
    }

    @Test
    void fullRegistrationVerificationResendAndPasswordResetFlowsWorkEndToEnd() throws Exception {
        // 1. Register creates unverified user and sends VerifyEmail to Mailpit
        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "Alice@Example.com",
                                "password", "InitialPass123!",
                                "fullName", "Alice"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.emailVerified").value(false));

        JsonNode firstSummary = waitForMessageCount(1);
        JsonNode verifyMail1 = fetchMessageDetail(firstSummary.get("messages").get(0).get("ID").asString());
        assertThat(verifyMail1.get("Subject").asString()).isEqualTo("Verify your StackUp email address");
        String firstVerifyToken = extractToken(verifyMail1.get("Text").asString());

        // 2. Unverified login is blocked with 403 EMAIL_NOT_VERIFIED
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "alice@example.com",
                                "password", "InitialPass123!"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("EMAIL_NOT_VERIFIED"));

        // 3. Resend verification invalidates first token and issues a new token
        mockMvc.perform(post("/auth/resend-verification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "alice@example.com"))))
                .andExpect(status().isAccepted());

        JsonNode secondSummary = waitForMessageCount(2);
        JsonNode verifyMail2 = fetchMessageDetail(secondSummary.get("messages").get(0).get("ID").asString());
        String secondVerifyToken = extractToken(verifyMail2.get("Text").asString());
        assertThat(secondVerifyToken).isNotEqualTo(firstVerifyToken);

        // Old verification token must fail
        mockMvc.perform(post("/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("token", firstVerifyToken))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ACTION_TOKEN"));

        // Cross-purpose replay (verify token passed to reset-password) must fail
        mockMvc.perform(post("/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "token", secondVerifyToken,
                                "newPassword", "OtherPass123!"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ACTION_TOKEN"));

        // 4. Consuming valid verification token verifies user and dispatches WelcomeEmail
        mockMvc.perform(post("/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("token", secondVerifyToken))))
                .andExpect(status().isNoContent());

        // Single-use: second consume of same token must fail
        mockMvc.perform(post("/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("token", secondVerifyToken))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ACTION_TOKEN"));

        User verifiedUser = userRepository.findByEmailIgnoreCase("alice@example.com").orElseThrow();
        assertThat(verifiedUser.isEmailVerified()).isTrue();
        assertThat(verifiedUser.getEmailVerifiedAt()).isNotNull();

        JsonNode welcomeSummary = waitForMessageCount(3);
        JsonNode welcomeMail = fetchMessageDetail(welcomeSummary.get("messages").get(0).get("ID").asString());
        assertThat(welcomeMail.get("Subject").asString()).isEqualTo("Welcome to StackUp");

        // 5. Verified user can now sign in and obtain a refresh cookie
        MvcResult loginResult = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "alice@example.com",
                                "password", "InitialPass123!"))))
                .andExpect(status().isOk())
                .andReturn();
        String refreshCookie = extractCookieValue(loginResult.getResponse().getHeader(HttpHeaders.SET_COOKIE));

        // 6. Unknown email on forgot-password still returns 202 and sends zero emails
        mockMvc.perform(post("/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "nobody@example.com"))))
                .andExpect(status().isAccepted());
        Thread.sleep(200);
        assertThat(fetchMessagesSummary().get("messages_count").asInt()).isEqualTo(3);

        // 7. Forgot password sends reset link, resets password, and revokes existing refresh tokens
        mockMvc.perform(post("/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "alice@example.com"))))
                .andExpect(status().isAccepted());

        JsonNode resetSummary = waitForMessageCount(4);
        JsonNode resetMail = fetchMessageDetail(resetSummary.get("messages").get(0).get("ID").asString());
        assertThat(resetMail.get("Subject").asString()).isEqualTo("Reset your StackUp password");
        String resetToken = extractToken(resetMail.get("Text").asString());

        mockMvc.perform(post("/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "token", resetToken,
                                "newPassword", "UpdatedPass456!"))))
                .andExpect(status().isNoContent());

        // Prior refresh token is revoked after password reset
        mockMvc.perform(post("/auth/refresh")
                        .cookie(new Cookie("stackup_refresh_token", refreshCookie)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));

        // Old password fails, new password succeeds
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "alice@example.com",
                                "password", "InitialPass123!"))))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "alice@example.com",
                                "password", "UpdatedPass456!"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    private String extractToken(String text) {
        Matcher matcher = TOKEN_PATTERN.matcher(text);
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private String extractCookieValue(String setCookieHeader) {
        assertThat(setCookieHeader).isNotBlank();
        String firstPart = setCookieHeader.split(";", 2)[0];
        return firstPart.substring(firstPart.indexOf('=') + 1);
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
}

package com.stackup.assessment_service.common.captcha;

import com.stackup.assessment_service.common.captcha.web.CaptchaInterceptor;
import com.stackup.assessment_service.testsupport.AbstractIntegrationTest;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CaptchaIntegrationTest extends AbstractIntegrationTest {

    private static HttpServer turnstileServer;

    @DynamicPropertySource
    static void registerTurnstileMock(DynamicPropertyRegistry registry) throws IOException {
        if (turnstileServer == null) {
            turnstileServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            turnstileServer.createContext("/siteverify", exchange -> {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                String responseJson;
                if (body.contains("\"response\":\"token-login\"")) {
                    responseJson = "{\"success\":true,\"action\":\"login\"}";
                } else if (body.contains("\"response\":\"token-register\"")) {
                    responseJson = "{\"success\":true,\"action\":\"register\"}";
                } else if (body.contains("\"response\":\"token-forgot\"")) {
                    responseJson = "{\"success\":true,\"action\":\"forgot_password\"}";
                } else if (body.contains("\"response\":\"token-resend\"")) {
                    responseJson = "{\"success\":true,\"action\":\"resend_verification\"}";
                } else if (body.contains("\"response\":\"token-change\"")) {
                    responseJson = "{\"success\":true,\"action\":\"change_password\"}";
                } else {
                    responseJson = "{\"success\":false,\"error-codes\":[\"invalid-input-response\"]}";
                }
                byte[] bytes = responseJson.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            });
            turnstileServer.start();
        }

        registry.add("app.captcha.enabled", () -> "true");
        registry.add("app.captcha.site-key", () -> "test-site-key");
        registry.add("app.captcha.secret-key", () -> "test-secret-key");
        registry.add("app.captcha.verify-url",
                () -> "http://127.0.0.1:" + turnstileServer.getAddress().getPort() + "/siteverify");
    }

    @AfterAll
    static void stopTurnstileServer() {
        if (turnstileServer != null) {
            turnstileServer.stop(0);
            turnstileServer = null;
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void publicCaptchaConfigAndAllProtectedAuthEndpointsEnforceTurnstile() throws Exception {
        mockMvc.perform(get("/auth/captcha-config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.provider").value("turnstile"))
                .andExpect(jsonPath("$.siteKey").value("test-site-key"));

        mockMvc.perform(options("/auth/login")
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Content-Type,X-Captcha-Token"))
                .andExpect(status().isOk());

        // Missing or wrong-action tokens are rejected
        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "bot@example.com",
                                "password", "Password123!",
                                "fullName", "Bot User"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CAPTCHA_FAILED"));

        mockMvc.perform(post("/auth/register")
                        .header(CaptchaInterceptor.CAPTCHA_HEADER, "token-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "bot@example.com",
                                "password", "Password123!",
                                "fullName", "Bot User"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CAPTCHA_FAILED"));

        // Register rejects non-blank honeypot field before persistence/email
        mockMvc.perform(post("/auth/register")
                        .header(CaptchaInterceptor.CAPTCHA_HEADER, "token-register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "honeypot@example.com",
                                "password", "Password123!",
                                "fullName", "Bot Field",
                                "website", "https://spam.example.com"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        // Valid token succeeds on register
        mockMvc.perform(post("/auth/register")
                        .header(CaptchaInterceptor.CAPTCHA_HEADER, "token-register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "human@example.com",
                                "password", "Password123!",
                                "fullName", "Human User"))))
                .andExpect(status().isCreated());

        // Resend verification & forgot password enforce tokens
        mockMvc.perform(post("/auth/resend-verification")
                        .header(CaptchaInterceptor.CAPTCHA_HEADER, "bad-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "human@example.com"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CAPTCHA_FAILED"));

        mockMvc.perform(post("/auth/resend-verification")
                        .header(CaptchaInterceptor.CAPTCHA_HEADER, "token-resend")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "human@example.com"))))
                .andExpect(status().isAccepted());

        mockMvc.perform(post("/auth/forgot-password")
                        .header(CaptchaInterceptor.CAPTCHA_HEADER, "token-forgot")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "human@example.com"))))
                .andExpect(status().isAccepted());

        // Mark verified and test adaptive login + CAPTCHA-free change-password
        User verified = new User();
        verified.setEmail("verified@example.com");
        verified.setPasswordHash(passwordEncoder.encode("Password123!"));
        verified.setFullName("Verified Human");
        verified.setRole(Role.CANDIDATE);
        verified.setEnabled(true);
        verified.setEmailVerified(true);
        verified.setEmailVerifiedAt(Instant.now());
        userRepository.saveAndFlush(verified);

        // First login succeeds without CAPTCHA
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "verified@example.com",
                                "password", "Password123!"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());

        // Three failed attempts trip adaptive CAPTCHA requirement
        for (int attempt = 1; attempt <= 2; attempt++) {
            mockMvc.perform(post("/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "email", "verified@example.com",
                                    "password", "WrongPass123!"))))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                    .andExpect(jsonPath("$.captchaRequired").doesNotExist());
        }

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "verified@example.com",
                                "password", "WrongPass123!"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                .andExpect(jsonPath("$.captchaRequired").value(true));

        // Subsequent login without CAPTCHA token is blocked even with correct password
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "verified@example.com",
                                "password", "Password123!"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CAPTCHA_FAILED"))
                .andExpect(jsonPath("$.captchaRequired").value(true));

        // Valid Turnstile token allows login to succeed
        MvcResult loginResult = mockMvc.perform(post("/auth/login")
                        .header(CaptchaInterceptor.CAPTCHA_HEADER, "token-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "verified@example.com",
                                "password", "Password123!"))))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode loginJson = objectMapper.readTree(loginResult.getResponse().getContentAsString());
        String accessToken = loginJson.get("accessToken").asString();

        // Authenticated change-password no longer requires CAPTCHA
        mockMvc.perform(post("/auth/change-password")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "currentPassword", "Password123!",
                                "newPassword", "NewPassword123!"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }
}

package com.stackup.assessment_service.auth;

import com.stackup.assessment_service.testsupport.AbstractIntegrationTest;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthAndAuthorizationIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void healthEndpointsReportUpAgainstTestcontainers() throws Exception {
        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void registerLoginRefreshAndLogoutFlowWorks() throws Exception {
        String registerBody = objectMapper.writeValueAsString(Map.of(
                "email", "Candidate@Example.com",
                "password", "StrongPass123!",
                "fullName", "Ada Lovelace"));

        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
                .andExpect(jsonPath("$.user.email").value("candidate@example.com"))
                .andExpect(jsonPath("$.user.role").value("CANDIDATE"))
                .andExpect(jsonPath("$.user.emailVerified").value(false));

        // Login before verification returns 403 EMAIL_NOT_VERIFIED
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "candidate@example.com",
                                "password", "StrongPass123!"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("EMAIL_NOT_VERIFIED"));

        // Duplicate registration (different casing) returns 409 Conflict with EMAIL_ALREADY_EXISTS
        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_EXISTS"));

        User registered = userRepository.findByEmailIgnoreCase("candidate@example.com").orElseThrow();
        registered.setEmailVerified(true);
        registered.setEmailVerifiedAt(Instant.now());
        userRepository.save(registered);

        MvcResult loginResult = login("candidate@example.com", "StrongPass123!");
        String accessToken = extractField(loginResult, "accessToken");
        String refreshCookie = loginResult.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(refreshCookie).contains("stackup_refresh_token=").contains("HttpOnly");
        String initialRefreshValue = extractCookieValue(refreshCookie);

        // /auth/me fails without Bearer token (AUTHENTICATION_REQUIRED), succeeds with Bearer token
        mockMvc.perform(get("/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

        mockMvc.perform(get("/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("candidate@example.com"))
                .andExpect(jsonPath("$.fullName").value("Ada Lovelace"));

        // Refresh rotates token in Redis and returns a new refresh cookie
        MvcResult refreshResult = mockMvc.perform(post("/auth/refresh")
                        .cookie(new Cookie("stackup_refresh_token", initialRefreshValue)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.user.email").value("candidate@example.com"))
                .andReturn();

        String rotatedRefreshValue = extractCookieValue(
                refreshResult.getResponse().getHeader(HttpHeaders.SET_COOKIE));
        assertThat(rotatedRefreshValue).isNotBlank().isNotEqualTo(initialRefreshValue);

        // Reusing old rotated token fails with 401 INVALID_REFRESH_TOKEN
        mockMvc.perform(post("/auth/refresh")
                        .cookie(new Cookie("stackup_refresh_token", initialRefreshValue)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));

        // Logout revokes active refresh token and clears cookie
        MvcResult logoutResult = mockMvc.perform(post("/auth/logout")
                        .cookie(new Cookie("stackup_refresh_token", rotatedRefreshValue)))
                .andExpect(status().isNoContent())
                .andReturn();

        assertThat(logoutResult.getResponse().getHeader(HttpHeaders.SET_COOKIE))
                .contains("Max-Age=0");

        mockMvc.perform(post("/auth/refresh")
                        .cookie(new Cookie("stackup_refresh_token", rotatedRefreshValue)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginRejectsInvalidCredentialsAndEnforcesValidation() throws Exception {
        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "not-an-email",
                                "password", "short",
                                "fullName", ""))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors.email").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.password").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.fullName").isNotEmpty());

        User user = createUser("user@example.com", "CorrectPass123!", "Test User", Role.CANDIDATE);

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", user.getEmail(),
                                "password", "WrongPass123!"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", user.getEmail(),
                                "password", "CorrectPass123!"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.user.role").value("CANDIDATE"));
    }

    @Test
    void roleBasedAuthorizationAndAccountDisablingWorkEndToEnd() throws Exception {
        User candidate = createUser("candidate@example.com", "Candidate123!", "Candidate User", Role.CANDIDATE);
        User admin = createUser("admin@example.com", "AdminPass123!", "Admin User", Role.ADMIN);

        MvcResult candidateLogin = login(candidate.getEmail(), "Candidate123!");
        String candidateToken = extractField(candidateLogin, "accessToken");
        String candidateRefresh = extractCookieValue(
                candidateLogin.getResponse().getHeader(HttpHeaders.SET_COOKIE));
        String adminToken = extractField(login(admin.getEmail(), "AdminPass123!"), "accessToken");

        // Candidate cannot access ADMIN endpoints
        mockMvc.perform(get("/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candidateToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        // Admin can list users and promote candidate -> CREATOR
        mockMvc.perform(get("/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        mockMvc.perform(patch("/users/{id}/role", candidate.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("role", "CREATOR"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CREATOR"));

        // Re-login as CREATOR still cannot access ADMIN /users
        String creatorToken = extractField(login(candidate.getEmail(), "Candidate123!"), "accessToken");
        mockMvc.perform(get("/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + creatorToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        // Admin cannot remove own ADMIN role
        mockMvc.perform(patch("/users/{id}/role", admin.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("role", "CANDIDATE"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        // Disabling candidate blocks access token, refresh token, and password login
        mockMvc.perform(patch("/users/{id}/status", candidate.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("enabled", false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));

        mockMvc.perform(get("/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candidateToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

        mockMvc.perform(post("/auth/refresh")
                        .cookie(new Cookie("stackup_refresh_token", candidateRefresh)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", candidate.getEmail(),
                                "password", "Candidate123!"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));
    }

    private User createUser(String email, String rawPassword, String fullName, Role role) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setFullName(fullName);
        user.setRole(role);
        user.setEnabled(true);
        user.setEmailVerified(true);
        user.setEmailVerifiedAt(Instant.now());
        return userRepository.save(user);
    }

    private MvcResult login(String email, String password) throws Exception {
        return mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", password))))
                .andExpect(status().isOk())
                .andReturn();
    }

    private String extractField(MvcResult result, String field) throws Exception {
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        return root.get(field).asString();
    }

    private String extractCookieValue(String setCookieHeader) {
        assertThat(setCookieHeader).isNotBlank();
        String firstPart = setCookieHeader.split(";", 2)[0];
        return firstPart.substring(firstPart.indexOf('=') + 1);
    }
}

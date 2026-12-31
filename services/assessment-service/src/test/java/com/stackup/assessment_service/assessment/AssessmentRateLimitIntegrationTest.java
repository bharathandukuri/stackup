package com.stackup.assessment_service.assessment;

import com.stackup.assessment_service.assessment.dto.CreateAssessmentRequest;
import com.stackup.assessment_service.assessment.model.Assessment;
import com.stackup.assessment_service.assessment.model.AssessmentStatus;
import com.stackup.assessment_service.assessment.repository.AssessmentRepository;
import com.stackup.assessment_service.auth.service.JwtService;
import com.stackup.assessment_service.common.ratelimit.web.RateLimitInterceptor;
import com.stackup.assessment_service.testsupport.TestcontainersConfiguration;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import com.stackup.assessment_service.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@TestPropertySource(properties = {
    "app.rate-limit.enabled=true",
    "app.rate-limit.rules.assessments-read.limit=2",
    "app.rate-limit.rules.assessments-read.refill-tokens=2",
    "app.rate-limit.rules.assessments-admin-write.limit=2"
})
class AssessmentRateLimitIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AssessmentRepository assessmentRepository;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @BeforeEach
    void resetRateLimitKeys() {
        Set<String> rlKeys = stringRedisTemplate.keys("rl:*");
        if (rlKeys != null && !rlKeys.isEmpty()) {
            stringRedisTemplate.delete(rlKeys);
        }
    }

    @Test
    void assessmentReadAndWriteEndpointsEnforceRateLimits() throws Exception {
        String adminJwt = createAdminJwt("assess-rl-admin@example.com");

        // assessments-read: limit=2
        for (int i = 0; i < 2; i++) {
            HttpResponse<String> ok = httpClient.send(
                    HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/assessments"))
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                            .GET()
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            assertThat(ok.statusCode()).isEqualTo(200);
            assertThat(ok.headers().firstValue(RateLimitInterceptor.HEADER_LIMIT)).contains("2");
        }

        HttpResponse<String> readBlocked = httpClient.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/assessments"))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .GET()
                .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(readBlocked.statusCode()).isEqualTo(429);
        assertThat(readBlocked.headers().firstValue("Retry-After")).isPresent();
        assertThat(readBlocked.body()).contains("\"code\":\"RATE_LIMIT_EXCEEDED\"");

        // assessments-admin-write: limit=2
        String body = objectMapper.writeValueAsString(
                new CreateAssessmentRequest("RL Test", null, null, 30, null, null));
        for (int i = 0; i < 2; i++) {
            HttpResponse<String> created = httpClient.send(
                    HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/assessments"))
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                            .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                            .POST(HttpRequest.BodyPublishers.ofString(body))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            assertThat(created.statusCode()).isEqualTo(201);
            assertThat(created.headers().firstValue(RateLimitInterceptor.HEADER_LIMIT)).contains("2");
        }

        HttpResponse<String> writeBlocked = httpClient.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/assessments"))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                        .POST(HttpRequest.BodyPublishers.ofString(body))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(writeBlocked.statusCode()).isEqualTo(429);
        assertThat(writeBlocked.headers().firstValue("Retry-After")).isPresent();
        assertThat(writeBlocked.body()).contains("\"code\":\"RATE_LIMIT_EXCEEDED\"");

        // assessments-resend-unsent: default limit=5 per minute
        Assessment published = new Assessment();
        published.setTitle("RL Resend Unsent");
        published.setStatus(AssessmentStatus.PUBLISHED);
        published.setDurationMinutes(30);
        published.setPublishedAt(java.time.Instant.now());
        published.setEndsAt(java.time.Instant.now().plus(java.time.Duration.ofHours(2)));
        Assessment savedPublished = assessmentRepository.saveAndFlush(published);

        for (int i = 0; i < 5; i++) {
            HttpResponse<String> ok = httpClient.send(
                    HttpRequest.newBuilder(URI.create(
                                    "http://localhost:" + port + "/assessments/" + savedPublished.getId()
                                            + "/invitations/resend-unsent"))
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                            .POST(HttpRequest.BodyPublishers.noBody())
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            assertThat(ok.statusCode()).isEqualTo(200);
            assertThat(ok.headers().firstValue(RateLimitInterceptor.HEADER_LIMIT)).contains("5");
        }

        HttpResponse<String> resendBlocked = httpClient.send(
                HttpRequest.newBuilder(URI.create(
                                "http://localhost:" + port + "/assessments/" + savedPublished.getId()
                                        + "/invitations/resend-unsent"))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .POST(HttpRequest.BodyPublishers.noBody())
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(resendBlocked.statusCode()).isEqualTo(429);
        assertThat(resendBlocked.headers().firstValue("Retry-After")).isPresent();
        assertThat(resendBlocked.body()).contains("\"code\":\"RATE_LIMIT_EXCEEDED\"");
    }

    private String createAdminJwt(String email) {
        User admin = userRepository.findByEmailIgnoreCase(email).orElseGet(() -> {
            User u = new User();
            u.setEmail(email);
            u.setPasswordHash(passwordEncoder.encode("StrongPass123!"));
            u.setFullName("Assessment Rate Limit Admin");
            u.setRole(Role.ADMIN);
            u.setEnabled(true);
            u.setEmailVerified(true);
            return userRepository.save(u);
        });
        return jwtService.generateAccessToken(admin);
    }
}

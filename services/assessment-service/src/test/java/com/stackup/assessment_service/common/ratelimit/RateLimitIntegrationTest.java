package com.stackup.assessment_service.common.ratelimit;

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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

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
    "app.rate-limit.rules.auth-me.limit=2",
    "server.request.header.forwarded.strategy=web-server",
    "server.tomcat.remoteip.remote-ip-header=X-Forwarded-For",
    "server.tomcat.remoteip.protocol-header=X-Forwarded-Proto",
    "server.tomcat.remoteip.internal-proxies=172\\\\.28\\\\.\\\\d{1,3}\\\\.\\\\d{1,3}|127\\\\.\\\\d{1,3}\\\\.\\\\d{1,3}\\\\.\\\\d{1,3}|::1|0:0:0:0:0:0:0:1"
})
class RateLimitIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @BeforeEach
    void resetState() {
        userRepository.deleteAll();
        Set<String> authKeys = stringRedisTemplate.keys("auth:*");
        if (authKeys != null && !authKeys.isEmpty()) {
            stringRedisTemplate.delete(authKeys);
        }
        Set<String> rlKeys = stringRedisTemplate.keys("rl:*");
        if (rlKeys != null && !rlKeys.isEmpty()) {
            stringRedisTemplate.delete(rlKeys);
        }
    }

    @Test
    void loginEnforcesStackedEmailHashAndIpLimitsBehindTrustedProxyChain() throws Exception {
        String targetEmail = "Victim@Example.com";

        // 5 attempts for the same normalized email from rotating client IPs hit the 5/min email rule.
        for (int i = 1; i <= 5; i++) {
            // Multi-hop header: attacker-spoofed hop + real client IP + trusted Caddy container IP
            String xff = "9.9.9.9, 198.51.100." + i + ", 172.28.0.2";
            HttpResponse<String> response = postLogin(targetEmail, xff);
            assertThat(response.statusCode()).isEqualTo(401);
        }

        // 6th attempt from another IP for the same email (different casing/whitespace) is blocked by email rule.
        HttpResponse<String> blockedByEmail = postLogin("  victim@example.com ", "203.0.113.50, 172.28.0.2");
        assertThat(blockedByEmail.statusCode()).isEqualTo(429);
        assertThat(blockedByEmail.headers().firstValue("Retry-After")).isPresent();
        assertThat(blockedByEmail.body()).contains("\"code\":\"RATE_LIMIT_EXCEEDED\"");

        // Ensure raw email PII never appears in Redis keys.
        Set<String> emailKeys = stringRedisTemplate.keys("rl:sw:auth-login-email:*");
        assertThat(emailKeys).hasSize(1);
        assertThat(emailKeys.iterator().next().toLowerCase())
                .doesNotContain("victim")
                .doesNotContain("example.com");

        // Different emails from the same real client IP share the 10/min IP bucket, ignoring spoofed left hop.
        for (int i = 1; i <= 10; i++) {
            String xff = "1.2.3." + i + ", 203.0.113.77, 172.28.0.2";
            HttpResponse<String> response = postLogin("user" + i + "@example.com", xff);
            assertThat(response.statusCode()).isEqualTo(401);
        }

        HttpResponse<String> blockedByIp = postLogin("user11@example.com", "8.8.8.8, 203.0.113.77, 172.28.0.2");
        assertThat(blockedByIp.statusCode()).isEqualTo(429);
        assertThat(blockedByIp.body()).contains("\"code\":\"RATE_LIMIT_EXCEEDED\"");

        // Different real client IP behind trusted Caddy is unaffected and starts with a fresh IP bucket.
        HttpResponse<String> otherClient = postLogin("user12@example.com", "203.0.113.78, 172.28.0.2");
        assertThat(otherClient.statusCode()).isEqualTo(401);
        assertThat(stringRedisTemplate.opsForZSet().zCard("rl:sw:auth-login-ip:ip:203.0.113.77")).isEqualTo(10L);
        assertThat(stringRedisTemplate.opsForZSet().zCard("rl:sw:auth-login-ip:ip:203.0.113.78")).isEqualTo(1L);
    }

    @Test
    void authenticatedEndpointRateLimitsByUserIdAcrossRotatingIps() throws Exception {
        User user = new User();
        user.setEmail("me-ratelimit@example.com");
        user.setFullName("Rate Limit User");
        user.setPasswordHash("hashed");
        user.setRole(Role.CANDIDATE);
        user.setEnabled(true);
        user.setEmailVerified(true);
        User saved = userRepository.save(user);
        String accessToken = jwtService.generateAccessToken(saved);

        for (int i = 1; i <= 2; i++) {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:" + port + "/auth/me"))
                    .header("Authorization", "Bearer " + accessToken)
                    .header("X-Forwarded-For", "198.51.100." + i + ", 172.28.0.2")
                    .GET()
                    .build();
            HttpResponse<String> res = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            assertThat(res.statusCode()).isEqualTo(200);
            assertThat(res.headers().firstValue(RateLimitInterceptor.HEADER_LIMIT)).contains("2");
        }

        // 3rd request from another IP still shares the user:<id> token bucket.
        HttpRequest blockedReq = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/auth/me"))
                .header("Authorization", "Bearer " + accessToken)
                .header("X-Forwarded-For", "198.51.100.99, 172.28.0.2")
                .GET()
                .build();
        HttpResponse<String> blockedRes = httpClient.send(blockedReq, HttpResponse.BodyHandlers.ofString());
        assertThat(blockedRes.statusCode()).isEqualTo(429);
        assertThat(blockedRes.body()).contains("\"code\":\"RATE_LIMIT_EXCEEDED\"");
        assertThat(stringRedisTemplate.hasKey("rl:tb:auth-me:user:" + saved.getId())).isTrue();
    }

    @Test
    void healthEndpointIsExemptFromRateLimiting() throws Exception {
        for (int i = 0; i < 15; i++) {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:" + port + "/health"))
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.headers().firstValue(RateLimitInterceptor.HEADER_LIMIT)).isEmpty();
        }
    }

    private HttpResponse<String> postLogin(String email, String xForwardedFor) throws Exception {
        String body = "{\"email\":\"" + email + "\",\"password\":\"WrongPass123!\"}";
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/auth/login"))
                .header("Content-Type", "application/json")
                .header("X-Forwarded-For", xForwardedFor)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }
}

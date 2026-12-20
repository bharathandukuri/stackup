package com.stackup.assessment_service.common.ratelimit;

import com.stackup.assessment_service.common.ratelimit.web.RateLimitInterceptor;
import com.stackup.assessment_service.testsupport.TestcontainersConfiguration;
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
    "app.rate-limit.rules.auth-register.limit=2",
    "server.request.header.forwarded.strategy=web-server",
    "server.tomcat.remoteip.remote-ip-header=X-Forwarded-For",
    "server.tomcat.remoteip.protocol-header=X-Forwarded-Proto",
    "server.tomcat.remoteip.internal-proxies=172\\\\.28\\\\.\\\\d{1,3}\\\\.\\\\d{1,3}"
})
class RateLimitUntrustedProxyIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @BeforeEach
    void clearRateLimitKeys() {
        Set<String> rlKeys = stringRedisTemplate.keys("rl:*");
        if (rlKeys != null && !rlKeys.isEmpty()) {
            stringRedisTemplate.delete(rlKeys);
        }
    }

    @Test
    void untrustedDirectCallerCannotSpoofXForwardedForToBypassIpLimit() throws Exception {
        // Limit overridden to 2 via app.rate-limit.rules.auth-register.limit=2.
        // Because 127.0.0.1 is NOT in internal-proxies, Tomcat ignores X-Forwarded-For.
        for (int i = 1; i <= 2; i++) {
            HttpResponse<String> response = postRegister("203.0.113." + i);
            assertThat(response.statusCode()).isEqualTo(400);
            assertThat(response.headers().firstValue(RateLimitInterceptor.HEADER_LIMIT)).contains("2");
        }

        HttpResponse<String> blocked = postRegister("203.0.113.99");
        assertThat(blocked.statusCode()).isEqualTo(429);
        assertThat(blocked.body()).contains("\"code\":\"RATE_LIMIT_EXCEEDED\"");
    }

    private HttpResponse<String> postRegister(String spoofedIp) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/auth/register"))
                .header("Content-Type", "application/json")
                .header("X-Forwarded-For", spoofedIp)
                .POST(HttpRequest.BodyPublishers.ofString("{}"))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }
}

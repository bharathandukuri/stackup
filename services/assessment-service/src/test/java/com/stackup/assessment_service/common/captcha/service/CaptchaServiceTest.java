package com.stackup.assessment_service.common.captcha.service;

import com.stackup.assessment_service.common.captcha.config.CaptchaProperties;
import com.stackup.assessment_service.common.captcha.model.CaptchaVerificationResult;
import com.stackup.assessment_service.common.exception.ErrorCode;
import com.sun.net.httpserver.HttpServer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class CaptchaServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private HttpServer server;
    private int statusToReturn = 200;
    private String bodyToReturn = "{\"success\":true}";
    private final AtomicReference<String> lastRequestBody = new AtomicReference<>();
    private final AtomicInteger callCount = new AtomicInteger();

    @BeforeEach
    void startMockServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/siteverify", exchange -> {
            callCount.incrementAndGet();
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            lastRequestBody.set(body);
            byte[] responseBytes = bodyToReturn.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(statusToReturn, responseBytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(responseBytes);
            }
        });
        server.start();
    }

    @AfterEach
    void stopMockServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void verifyAllowsRequestsWithoutHttpCallWhenDisabled() {
        CaptchaProperties properties = baseProperties(false);
        CaptchaService service = createService(properties, new SimpleMeterRegistry());

        CaptchaVerificationResult result = service.verify(null, "1.2.3.4", "login");

        assertThat(result.allowed()).isTrue();
        assertThat(callCount.get()).isZero();
    }

    @Test
    void verifyRejectsMissingTokenWithBadRequest() {
        CaptchaProperties properties = baseProperties(true);
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        CaptchaService service = createService(properties, registry);

        CaptchaVerificationResult result = service.verify("   ", "1.2.3.4", "login");

        assertThat(result.allowed()).isFalse();
        assertThat(result.rejectionStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(result.errorCode()).isEqualTo(ErrorCode.CAPTCHA_FAILED);
        assertThat(callCount.get()).isZero();
        assertThat(registry.counter("stackup.captcha.verifications",
                "provider", "turnstile", "outcome", "failed", "reason", "missing").count())
                .isEqualTo(1.0);
    }

    @Test
    void verifySucceedsForValidTokenAndForwardsRemoteIp() throws Exception {
        CaptchaProperties properties = baseProperties(true);
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        CaptchaService service = createService(properties, registry);
        bodyToReturn = "{\"success\":true,\"action\":\"login\"}";

        CaptchaVerificationResult result = service.verify("valid-token", "203.0.113.10", "login");

        assertThat(result.allowed()).isTrue();
        assertThat(callCount.get()).isEqualTo(1);
        JsonNode sent = objectMapper.readTree(lastRequestBody.get());
        assertThat(sent.get("secret").asString()).isEqualTo("test-secret");
        assertThat(sent.get("response").asString()).isEqualTo("valid-token");
        assertThat(sent.get("remoteip").asString()).isEqualTo("203.0.113.10");
        assertThat(registry.counter("stackup.captcha.verifications",
                "provider", "turnstile", "outcome", "verified", "reason", "ok").count())
                .isEqualTo(1.0);
    }

    @Test
    void verifyRejectsTurnstileFailureAndActionMismatch() {
        CaptchaProperties properties = baseProperties(true);
        CaptchaService service = createService(properties, new SimpleMeterRegistry());

        bodyToReturn = "{\"success\":false,\"error-codes\":[\"invalid-input-response\"]}";
        CaptchaVerificationResult rejected = service.verify("bad-token", "203.0.113.10", "login");
        assertThat(rejected.allowed()).isFalse();
        assertThat(rejected.errorCode()).isEqualTo(ErrorCode.CAPTCHA_FAILED);

        bodyToReturn = "{\"success\":true,\"action\":\"register\"}";
        CaptchaVerificationResult mismatch = service.verify("other-token", "203.0.113.10", "login");
        assertThat(mismatch.allowed()).isFalse();
        assertThat(mismatch.errorCode()).isEqualTo(ErrorCode.CAPTCHA_FAILED);
    }

    @Test
    void verifyRespectsFailClosedAndFailOpenOnProviderErrors() {
        statusToReturn = 502;
        bodyToReturn = "bad gateway";

        CaptchaProperties failClosedProps = baseProperties(true);
        failClosedProps.setFailClosed(true);
        CaptchaService closedService = createService(failClosedProps, new SimpleMeterRegistry());
        CaptchaVerificationResult closedResult = closedService.verify("token", "1.2.3.4", "login");
        assertThat(closedResult.allowed()).isFalse();
        assertThat(closedResult.rejectionStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(closedResult.errorCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE);

        CaptchaProperties failOpenProps = baseProperties(true);
        failOpenProps.setFailClosed(false);
        CaptchaService openService = createService(failOpenProps, new SimpleMeterRegistry());
        CaptchaVerificationResult openResult = openService.verify("token", "1.2.3.4", "login");
        assertThat(openResult.allowed()).isTrue();
    }

    @Test
    void captchaPropertiesRequireKeysWhenEnabled() {
        CaptchaProperties props = new CaptchaProperties();
        assertThat(props.isCredentialsConfiguredWhenEnabled()).isTrue();

        props.setEnabled(true);
        assertThat(props.isCredentialsConfiguredWhenEnabled()).isFalse();

        props.setSiteKey("site");
        props.setSecretKey("secret");
        assertThat(props.isCredentialsConfiguredWhenEnabled()).isTrue();
    }

    private CaptchaProperties baseProperties(boolean enabled) {
        CaptchaProperties properties = new CaptchaProperties();
        properties.setEnabled(enabled);
        properties.setSiteKey("test-site");
        properties.setSecretKey("test-secret");
        properties.setVerifyUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/siteverify");
        properties.setTimeout(Duration.ofSeconds(2));
        return properties;
    }

    @SuppressWarnings("unchecked")
    private CaptchaService createService(CaptchaProperties properties, SimpleMeterRegistry registry) {
        ObjectProvider<RestClient.Builder> emptyProvider = new ObjectProvider<>() {
            @Override
            public RestClient.Builder getObject() {
                return RestClient.builder();
            }

            @Override
            public RestClient.Builder getIfAvailable() {
                return RestClient.builder();
            }

            @Override
            public RestClient.Builder getIfUnique() {
                return RestClient.builder();
            }
        };
        return new CaptchaService(properties, emptyProvider, objectMapper, registry);
    }
}

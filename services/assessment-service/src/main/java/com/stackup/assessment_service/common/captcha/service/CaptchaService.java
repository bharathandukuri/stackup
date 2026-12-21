package com.stackup.assessment_service.common.captcha.service;

import com.stackup.assessment_service.common.captcha.config.CaptchaProperties;
import com.stackup.assessment_service.common.captcha.model.CaptchaVerificationResult;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.http.HttpClient;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class CaptchaService {

    private static final Logger log = LoggerFactory.getLogger(CaptchaService.class);

    private static final String METRIC_NAME = "stackup.captcha.verifications";

    private final CaptchaProperties properties;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final MeterRegistry meterRegistry;

    @Autowired
    public CaptchaService(
            CaptchaProperties properties,
            ObjectProvider<RestClient.Builder> restClientBuilderProvider,
            ObjectMapper objectMapper,
            MeterRegistry meterRegistry) {
        this(
                properties,
                buildRestClient(restClientBuilderProvider.getIfAvailable(RestClient::builder), properties),
                objectMapper,
                meterRegistry);
    }

    CaptchaService(
            CaptchaProperties properties,
            RestClient restClient,
            ObjectMapper objectMapper,
            MeterRegistry meterRegistry) {
        this.properties = properties;
        this.restClient = restClient;
        this.objectMapper = objectMapper;
        this.meterRegistry = meterRegistry;
    }

    private static RestClient buildRestClient(RestClient.Builder builder, CaptchaProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.getTimeout())
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.getTimeout());
        return builder.clone().requestFactory(requestFactory).build();
    }

    public CaptchaVerificationResult verify(String token, String remoteIp, String expectedAction) {
        if (!properties.isEnabled()) {
            return CaptchaVerificationResult.ok();
        }

        if (token == null || token.isBlank()) {
            recordOutcome("failed", "missing");
            return CaptchaVerificationResult.failed("Please complete the security verification challenge.");
        }

        try {
            Map<String, String> payload = new LinkedHashMap<>();
            payload.put("secret", properties.getSecretKey());
            payload.put("response", token.trim());
            if (remoteIp != null && !remoteIp.isBlank() && !"unknown".equals(remoteIp)) {
                payload.put("remoteip", remoteIp);
            }

            String rawBody = restClient.post()
                    .uri(properties.getVerifyUrl())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(String.class);

            if (rawBody == null || rawBody.isBlank()) {
                return handleProviderError(new IllegalStateException("Empty Turnstile verify response"));
            }

            JsonNode root = objectMapper.readTree(rawBody);
            boolean success = root.path("success").asBoolean(false);
            if (!success) {
                recordOutcome("failed", "rejected");
                log.debug("Turnstile verification rejected action={} errors={}",
                        expectedAction, root.path("error-codes"));
                return CaptchaVerificationResult.failed("Security verification failed. Please try again.");
            }

            if (expectedAction != null && !expectedAction.isBlank()) {
                String actualAction = root.path("action").asString("");
                if (!actualAction.isBlank() && !expectedAction.equals(actualAction)) {
                    recordOutcome("failed", "action_mismatch");
                    log.warn("Turnstile action mismatch expected={} actual={}", expectedAction, actualAction);
                    return CaptchaVerificationResult.failed(
                            "Security verification expired or does not match this action.");
                }
            }

            recordOutcome("verified", "ok");
            return CaptchaVerificationResult.ok();
        } catch (RestClientException | JacksonException ex) {
            return handleProviderError(ex);
        }
    }

    private CaptchaVerificationResult handleProviderError(Exception ex) {
        recordOutcome("error", ex.getClass().getSimpleName());
        if (properties.isFailClosed()) {
            log.warn("Turnstile verification error (fail-closed): {}", ex.getMessage());
            return CaptchaVerificationResult.unavailable(
                    "Security verification is temporarily unavailable. Please try again shortly.");
        }
        log.warn("Turnstile verification error (fail-open, allowing request): {}", ex.getMessage());
        return CaptchaVerificationResult.ok();
    }

    private void recordOutcome(String outcome, String reason) {
        if (meterRegistry == null) {
            return;
        }
        meterRegistry.counter(
                METRIC_NAME,
                "provider", properties.getProvider(),
                "outcome", outcome,
                "reason", reason).increment();
    }
}

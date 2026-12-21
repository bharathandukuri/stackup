package com.stackup.assessment_service.common.captcha.web;

import com.stackup.assessment_service.common.captcha.annotation.VerifyCaptcha;
import com.stackup.assessment_service.common.captcha.config.CaptchaProperties;
import com.stackup.assessment_service.common.captcha.model.CaptchaVerificationResult;
import com.stackup.assessment_service.common.captcha.service.AdaptiveLoginCaptchaService;
import com.stackup.assessment_service.common.captcha.service.CaptchaService;
import com.stackup.assessment_service.common.exception.ApiErrorResponse;
import com.stackup.assessment_service.common.ratelimit.resolver.ClientIpResolver;
import com.stackup.assessment_service.common.ratelimit.resolver.NormalizedLoginEmailKeyResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Enforces {@link VerifyCaptcha} annotations by validating the {@code X-Captcha-Token}
 * header with {@link CaptchaService}.
 */
public class CaptchaInterceptor implements HandlerInterceptor {

    public static final String CAPTCHA_HEADER = "X-Captcha-Token";

    private final CaptchaProperties properties;
    private final CaptchaService captchaService;
    private final AdaptiveLoginCaptchaService adaptiveLoginCaptchaService;
    private final ClientIpResolver clientIpResolver;
    private final ObjectMapper objectMapper;

    public CaptchaInterceptor(
            CaptchaProperties properties,
            CaptchaService captchaService,
            AdaptiveLoginCaptchaService adaptiveLoginCaptchaService,
            ClientIpResolver clientIpResolver,
            ObjectMapper objectMapper) {
        this.properties = properties;
        this.captchaService = captchaService;
        this.adaptiveLoginCaptchaService = adaptiveLoginCaptchaService;
        this.clientIpResolver = clientIpResolver;
        this.objectMapper = objectMapper;
    }

    @Override
    public boolean preHandle(
            HttpServletRequest request,
            HttpServletResponse response,
            Object handler) throws Exception {
        if (!properties.isEnabled()
                || "OPTIONS".equalsIgnoreCase(request.getMethod())
                || !(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }

        VerifyCaptcha annotation = handlerMethod.getMethodAnnotation(VerifyCaptcha.class);
        if (annotation == null) {
            return true;
        }

        String clientIp = clientIpResolver.resolve(request);
        if (annotation.adaptive()) {
            String email = NormalizedLoginEmailKeyResolver.extractNormalizedEmail(request, objectMapper)
                    .orElse(null);
            if (!adaptiveLoginCaptchaService.isCaptchaRequired(clientIp, email)) {
                return true;
            }
        }

        String token = request.getHeader(CAPTCHA_HEADER);
        CaptchaVerificationResult result = captchaService.verify(token, clientIp, annotation.action());

        if (result.allowed()) {
            return true;
        }

        writeRejectedResponse(request, response, result, annotation.adaptive());
        return false;
    }

    private void writeRejectedResponse(
            HttpServletRequest request,
            HttpServletResponse response,
            CaptchaVerificationResult result,
            boolean adaptive) throws IOException {
        HttpStatus status = result.rejectionStatus();
        ApiErrorResponse body = ApiErrorResponse.withCaptchaRequired(
                status.value(),
                status.getReasonPhrase(),
                result.errorCode(),
                result.message(),
                request.getRequestURI(),
                adaptive);

        response.setStatus(status.value());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        objectMapper.writeValue(response.getWriter(), body);
    }
}

package com.stackup.assessment_service.common.exception;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiErrorResponse(
        int status,
        String error,
        ErrorCode code,
        String message,
        String path,
        Instant timestamp,
        Map<String, String> fieldErrors,
        Boolean captchaRequired
) {
    public static ApiErrorResponse of(
            int status, String error, ErrorCode code, String message, String path) {
        return new ApiErrorResponse(status, error, code, message, path, Instant.now(), null, null);
    }

    public static ApiErrorResponse withCaptchaRequired(
            int status, String error, ErrorCode code, String message, String path, boolean captchaRequired) {
        return new ApiErrorResponse(
                status,
                error,
                code,
                message,
                path,
                Instant.now(),
                null,
                captchaRequired ? Boolean.TRUE : null);
    }

    public static ApiErrorResponse validation(
            int status,
            String error,
            ErrorCode code,
            String message,
            String path,
            Map<String, String> fieldErrors) {
        return new ApiErrorResponse(status, error, code, message, path, Instant.now(), fieldErrors, null);
    }
}

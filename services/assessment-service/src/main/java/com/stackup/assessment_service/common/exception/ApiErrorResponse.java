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
        Map<String, String> fieldErrors
) {
    public static ApiErrorResponse of(
            int status, String error, ErrorCode code, String message, String path) {
        return new ApiErrorResponse(status, error, code, message, path, Instant.now(), null);
    }

    public static ApiErrorResponse validation(
            int status,
            String error,
            ErrorCode code,
            String message,
            String path,
            Map<String, String> fieldErrors) {
        return new ApiErrorResponse(status, error, code, message, path, Instant.now(), fieldErrors);
    }
}

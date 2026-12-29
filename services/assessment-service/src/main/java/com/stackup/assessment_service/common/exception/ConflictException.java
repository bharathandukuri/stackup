package com.stackup.assessment_service.common.exception;

/**
 * Thrown when an operation conflicts with existing domain state (duplicates,
 * dependent references, locked resources, or stale optimistic versions).
 */
public class ConflictException extends RuntimeException {

    private final ErrorCode errorCode;

    public ConflictException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }
}

package com.stackup.assessment_service.auth.exception;

public class InvalidActionTokenException extends RuntimeException {

    public InvalidActionTokenException(String message) {
        super(message);
    }
}

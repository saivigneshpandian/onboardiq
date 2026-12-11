package com.onboardiq.exception;

/** Mapped to 400, for business-rule errors that Bean Validation cannot express. */
public class BadRequestException extends RuntimeException {
    public BadRequestException(String message) {
        super(message);
    }
}

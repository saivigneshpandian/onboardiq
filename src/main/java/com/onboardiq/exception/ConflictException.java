package com.onboardiq.exception;

/** Mapped to 409, for example a duplicate email or a second template for the same day. */
public class ConflictException extends RuntimeException {
    public ConflictException(String message) {
        super(message);
    }
}

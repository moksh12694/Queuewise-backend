package com.queuewise.app.exception;

/**
 * Thrown for invalid client requests that aren't covered by Bean Validation,
 * e.g. "email already in use", "service is inactive".
 * GlobalExceptionHandler converts this to HTTP 400.
 */
public class BadRequestException extends RuntimeException {
    public BadRequestException(String message) {
        super(message);
    }
}

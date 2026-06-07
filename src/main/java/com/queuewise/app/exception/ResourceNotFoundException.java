package com.queuewise.app.exception;

/**
 * Thrown when a requested entity doesn't exist.
 * GlobalExceptionHandler converts this to HTTP 404.
 *
 * RuntimeException (unchecked) is used so we don't have to declare it in throws
 * clauses everywhere — typical for business exceptions in Spring apps.
 */
public class ResourceNotFoundException extends RuntimeException {
    public ResourceNotFoundException(String message) {
        super(message);
    }
}

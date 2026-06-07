package com.queuewise.app.exception;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.time.Instant;
import java.util.List;

/**
 * Uniform error response body. All error responses share this shape, which makes
 * frontend / mobile parsing predictable.
 */
@Getter
@Builder
@AllArgsConstructor
public class ApiError {
    private Instant timestamp;
    private int status;
    private String error;       // short label, e.g. "Bad Request"
    private String message;     // human-readable detail
    private String path;        // the request URI
    private List<String> details; // optional field-level validation messages
}

package com.queuewise.app.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Request body for POST /api/auth/signup
 *
 * Validation annotations (from jakarta.validation):
 *   @NotBlank   - string must be non-null AND not just whitespace
 *   @Email      - must look like an email
 *   @Size       - min/max length
 *
 * These run only when the controller marks the parameter with @Valid.
 * If validation fails, Spring throws MethodArgumentNotValidException — we'll
 * catch this in GlobalExceptionHandler and return a clean 400 response.
 *
 * NOTE: We intentionally do NOT accept a "role" field here. New signups always
 * become USER. Promoting someone to ADMIN should be a separate admin-only action,
 * never something the client picks for themselves.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SignupRequest {

    @NotBlank(message = "Name is required")
    @Size(min = 2, max = 100, message = "Name must be between 2 and 100 characters")
    private String name;

    @NotBlank(message = "Email is required")
    @Email(message = "Email must be valid")
    private String email;

    @NotBlank(message = "Password is required")
    @Size(min = 6, max = 100, message = "Password must be at least 6 characters")
    private String password;
}

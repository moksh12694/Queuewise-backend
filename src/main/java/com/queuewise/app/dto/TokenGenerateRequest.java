package com.queuewise.app.dto;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Request body for POST /api/tokens.
 * The caller only specifies WHICH counter to join — the server figures out
 * the token number, status, and timestamps.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TokenGenerateRequest {

    @NotNull(message = "serviceCounterId is required")
    private Long serviceCounterId;
}

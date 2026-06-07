package com.queuewise.app.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Request body for creating or updating a service counter.
 * Same shape used for POST and PUT.
 *
 * @Pattern  - regex constraint. We restrict the prefix to A-Z and digits so
 *             token numbers stay readable.
 * @Min/@Max - numeric bounds for service time (1 min – 600 min).
 *
 * Note: "active" and "nextTokenSequence" are NOT accepted from the client —
 * those are server-controlled fields. Activate/deactivate has its own endpoints,
 * and the sequence is managed by the token-issuance flow.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ServiceCounterRequest {

    @NotBlank(message = "Name is required")
    @Size(max = 100)
    private String name;

    @Size(max = 500)
    private String description;

    @NotBlank(message = "Token prefix is required")
    @Pattern(regexp = "^[A-Z0-9]{1,10}$",
            message = "Prefix must be 1–10 uppercase letters or digits")
    private String tokenPrefix;

    @NotNull(message = "Average service time is required")
    @Min(value = 1, message = "Average service time must be at least 1 minute")
    @Max(value = 600, message = "Average service time can't exceed 600 minutes")
    private Integer avgServiceTimeMinutes;
}

package com.queuewise.app.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * Response shape for service counter endpoints. We deliberately omit
 * "nextTokenSequence" because it's an internal counter, not API-relevant.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ServiceCounterResponse {
    private Long id;
    private String name;
    private String description;
    private String tokenPrefix;
    private Integer avgServiceTimeMinutes;
    private Boolean active;
    private Instant createdAt;
    private Instant updatedAt;
}

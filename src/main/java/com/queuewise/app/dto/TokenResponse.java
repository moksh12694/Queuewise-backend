package com.queuewise.app.dto;

import com.queuewise.app.entity.TokenStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * Response shape for token endpoints.
 *
 * Includes derived (computed) fields:
 *   peopleAhead             - number of WAITING tokens created before this one
 *   estimatedWaitMinutes    - peopleAhead × avgServiceTimeMinutes
 *
 * Derived fields live on the DTO, not the entity — they're computed on read.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TokenResponse {
    private Long id;
    private String tokenNumber;
    private TokenStatus status;

    private Long serviceCounterId;
    private String serviceCounterName;

    private Long userId;
    private String userName;

    private Instant createdAt;
    private Instant calledAt;
    private Instant finishedAt;

    /** Derived fields */
    private Long peopleAhead;
    private Long estimatedWaitMinutes;
}

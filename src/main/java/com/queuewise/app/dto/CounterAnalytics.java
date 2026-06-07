package com.queuewise.app.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Analytics snapshot for a single counter.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CounterAnalytics {
    private Long counterId;
    private String counterName;
    private Boolean active;
    private long waitingCount;
    private long inProgressCount;
    private long activeCount;             // waiting + in-progress
    private long completedCount;
    private long cancelledCount;
    private long skippedCount;
    private long avgWaitMinutes;          // historical average
    private long currentEstimatedWaitMinutes; // waitingCount * avg-service-time
}

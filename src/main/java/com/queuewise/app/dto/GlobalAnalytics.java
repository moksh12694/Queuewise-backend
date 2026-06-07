package com.queuewise.app.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * System-wide analytics summary plus per-counter breakdown.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GlobalAnalytics {
    private long totalCounters;
    private long activeCounters;
    private long totalWaiting;
    private long totalInProgress;
    private long totalActive;
    private long totalCompletedAllTime;
    private List<CounterAnalytics> counters;
}

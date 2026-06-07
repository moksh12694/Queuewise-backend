package com.queuewise.app.service;

import com.queuewise.app.dto.CounterAnalytics;
import com.queuewise.app.dto.GlobalAnalytics;
import com.queuewise.app.entity.ServiceCounter;
import com.queuewise.app.entity.TokenStatus;
import com.queuewise.app.exception.ResourceNotFoundException;
import com.queuewise.app.repository.ServiceCounterRepository;
import com.queuewise.app.repository.TokenRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Read-only analytics. @Transactional(readOnly=true) gives Hibernate a hint
 * to skip dirty-checking and use a read-only DB session.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AnalyticsService {

    private final ServiceCounterRepository counterRepository;
    private final TokenRepository tokenRepository;

    public CounterAnalytics forCounter(Long counterId) {
        ServiceCounter c = counterRepository.findById(counterId).orElseThrow(() ->
                new ResourceNotFoundException("Service counter not found with id " + counterId));
        return build(c);
    }

    public GlobalAnalytics global() {
        List<ServiceCounter> all = counterRepository.findAll();
        List<CounterAnalytics> per = all.stream().map(this::build).toList();

        long activeCounters = all.stream().filter(ServiceCounter::getActive).count();
        long totalWaiting = per.stream().mapToLong(CounterAnalytics::getWaitingCount).sum();
        long totalInProgress = per.stream().mapToLong(CounterAnalytics::getInProgressCount).sum();
        long totalCompleted = per.stream().mapToLong(CounterAnalytics::getCompletedCount).sum();

        return GlobalAnalytics.builder()
                .totalCounters(all.size())
                .activeCounters(activeCounters)
                .totalWaiting(totalWaiting)
                .totalInProgress(totalInProgress)
                .totalActive(totalWaiting + totalInProgress)
                .totalCompletedAllTime(totalCompleted)
                .counters(per)
                .build();
    }

    // ---------- helper ----------

    private CounterAnalytics build(ServiceCounter c) {
        long waiting     = tokenRepository.countByServiceCounterIdAndStatus(c.getId(), TokenStatus.WAITING);
        long inProgress  = tokenRepository.countByServiceCounterIdAndStatus(c.getId(), TokenStatus.IN_PROGRESS);
        long completed   = tokenRepository.countByServiceCounterIdAndStatus(c.getId(), TokenStatus.COMPLETED);
        long cancelled   = tokenRepository.countByServiceCounterIdAndStatus(c.getId(), TokenStatus.CANCELLED);
        long skipped     = tokenRepository.countByServiceCounterIdAndStatus(c.getId(), TokenStatus.SKIPPED);

        Double avgSeconds = tokenRepository.avgWaitSecondsForCounter(c.getId());
        long avgWaitMin   = avgSeconds == null ? 0 : Math.round(avgSeconds / 60.0);

        long estimatedNow = waiting * c.getAvgServiceTimeMinutes();

        return CounterAnalytics.builder()
                .counterId(c.getId())
                .counterName(c.getName())
                .active(c.getActive())
                .waitingCount(waiting)
                .inProgressCount(inProgress)
                .activeCount(waiting + inProgress)
                .completedCount(completed)
                .cancelledCount(cancelled)
                .skippedCount(skipped)
                .avgWaitMinutes(avgWaitMin)
                .currentEstimatedWaitMinutes(estimatedNow)
                .build();
    }
}

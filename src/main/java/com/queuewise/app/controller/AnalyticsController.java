package com.queuewise.app.controller;

import com.queuewise.app.dto.CounterAnalytics;
import com.queuewise.app.dto.GlobalAnalytics;
import com.queuewise.app.service.AnalyticsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 *   GET /api/analytics                  - admin: global summary
 *   GET /api/analytics/counter/{id}     - per-counter analytics (any user)
 */
@RestController
@RequestMapping("/analytics")
@RequiredArgsConstructor
@Tag(name = "Analytics", description = "Queue and token analytics")
public class AnalyticsController {

    private final AnalyticsService analyticsService;

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "System-wide analytics (ADMIN)")
    public ResponseEntity<GlobalAnalytics> global() {
        return ResponseEntity.ok(analyticsService.global());
    }

    @GetMapping("/counter/{id}")
    @Operation(summary = "Per-counter analytics")
    public ResponseEntity<CounterAnalytics> forCounter(@PathVariable Long id) {
        return ResponseEntity.ok(analyticsService.forCounter(id));
    }
}

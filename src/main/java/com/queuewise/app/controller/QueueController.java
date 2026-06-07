package com.queuewise.app.controller;

import com.queuewise.app.dto.TokenResponse;
import com.queuewise.app.service.QueueService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * Admin-only queue operations.
 *
 *   POST /api/queue/{counterId}/next     - move oldest WAITING to IN_PROGRESS
 *   POST /api/queue/{counterId}/complete - mark IN_PROGRESS as COMPLETED
 *   POST /api/queue/{counterId}/skip     - mark IN_PROGRESS as SKIPPED
 */
@RestController
@RequestMapping("/queue")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Queue", description = "Admin queue processing (call next, complete, skip)")
public class QueueController {

    private final QueueService queueService;

    @PostMapping("/{counterId}/next")
    @Operation(summary = "Call the next waiting token (ADMIN)")
    public ResponseEntity<TokenResponse> callNext(@PathVariable Long counterId) {
        return ResponseEntity.ok(queueService.callNext(counterId));
    }

    @PostMapping("/{counterId}/complete")
    @Operation(summary = "Complete the in-progress token (ADMIN)")
    public ResponseEntity<TokenResponse> complete(@PathVariable Long counterId) {
        return ResponseEntity.ok(queueService.complete(counterId));
    }

    @PostMapping("/{counterId}/skip")
    @Operation(summary = "Skip the in-progress token (ADMIN)")
    public ResponseEntity<TokenResponse> skip(@PathVariable Long counterId) {
        return ResponseEntity.ok(queueService.skip(counterId));
    }
}

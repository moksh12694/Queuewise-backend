package com.queuewise.app.controller;

import com.queuewise.app.dto.ServiceCounterRequest;
import com.queuewise.app.dto.ServiceCounterResponse;
import com.queuewise.app.service.ServiceCounterService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * REST endpoints for managing service counters.
 *
 * @PreAuthorize("hasRole('ADMIN')") - method-level security check.
 *   Spring Security verifies the current user has authority "ROLE_ADMIN" before
 *   the method runs. If not, AccessDeniedException is thrown → handled as 403.
 *
 * Full URLs (after the /api prefix):
 *   POST   /api/services
 *   GET    /api/services            (active only)
 *   GET    /api/services/all        (admin: all)
 *   GET    /api/services/{id}
 *   PUT    /api/services/{id}
 *   PATCH  /api/services/{id}/activate
 *   PATCH  /api/services/{id}/deactivate
 */
@RestController
@RequestMapping("/services")
@RequiredArgsConstructor
@Tag(name = "Service Counters", description = "Manage service counters / queues")
public class ServiceCounterController {

    private final ServiceCounterService service;

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Create a new service counter (ADMIN)")
    public ResponseEntity<ServiceCounterResponse> create(
            @Valid @RequestBody ServiceCounterRequest request) {
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(service.create(request));
    }

    @GetMapping
    @Operation(summary = "List all active counters")
    public ResponseEntity<List<ServiceCounterResponse>> listActive() {
        return ResponseEntity.ok(service.listActive());
    }

    @GetMapping("/all")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "List all counters including inactive (ADMIN)")
    public ResponseEntity<List<ServiceCounterResponse>> listAll() {
        return ResponseEntity.ok(service.listAll());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get one counter by id")
    public ResponseEntity<ServiceCounterResponse> getOne(@PathVariable Long id) {
        return ResponseEntity.ok(service.getById(id));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Update a counter (ADMIN)")
    public ResponseEntity<ServiceCounterResponse> update(
            @PathVariable Long id,
            @Valid @RequestBody ServiceCounterRequest request) {
        return ResponseEntity.ok(service.update(id, request));
    }

    @PatchMapping("/{id}/activate")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Activate a counter (ADMIN)")
    public ResponseEntity<ServiceCounterResponse> activate(@PathVariable Long id) {
        return ResponseEntity.ok(service.activate(id));
    }

    @PatchMapping("/{id}/deactivate")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Deactivate a counter (ADMIN)")
    public ResponseEntity<ServiceCounterResponse> deactivate(@PathVariable Long id) {
        return ResponseEntity.ok(service.deactivate(id));
    }
}

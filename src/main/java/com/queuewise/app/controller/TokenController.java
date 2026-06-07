package com.queuewise.app.controller;

import com.queuewise.app.dto.TokenGenerateRequest;
import com.queuewise.app.dto.TokenResponse;
import com.queuewise.app.service.TokenService;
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
 * REST endpoints for tokens.
 *
 *   POST   /api/tokens                 - generate a token (any logged-in user)
 *   GET    /api/tokens/{id}            - get one token (with peopleAhead + ETA)
 *   GET    /api/tokens/me              - my tokens (history)
 *   GET    /api/tokens/queue/{counterId} - admin: live waiting queue at counter
 *   PATCH  /api/tokens/{id}/cancel     - cancel my token
 */
@RestController
@RequestMapping("/tokens")
@RequiredArgsConstructor
@Tag(name = "Tokens", description = "Generate, view, and cancel tokens")
public class TokenController {

    private final TokenService tokenService;

    @PostMapping
    @Operation(summary = "Generate a token for a service counter")
    public ResponseEntity<TokenResponse> generate(@Valid @RequestBody TokenGenerateRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(tokenService.generate(req));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get token details (peopleAhead + ETA)")
    public ResponseEntity<TokenResponse> getOne(@PathVariable Long id) {
        return ResponseEntity.ok(tokenService.getById(id));
    }

    @GetMapping("/me")
    @Operation(summary = "List the current user's tokens")
    public ResponseEntity<List<TokenResponse>> myTokens() {
        return ResponseEntity.ok(tokenService.getMyTokens());
    }

    @GetMapping("/queue/{counterId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "List the live WAITING queue at a counter (ADMIN)")
    public ResponseEntity<List<TokenResponse>> queueAt(@PathVariable Long counterId) {
        return ResponseEntity.ok(tokenService.getQueueAt(counterId));
    }

    @PatchMapping("/{id}/cancel")
    @Operation(summary = "Cancel a WAITING token (owner or ADMIN)")
    public ResponseEntity<TokenResponse> cancel(@PathVariable Long id) {
        return ResponseEntity.ok(tokenService.cancel(id));
    }
}

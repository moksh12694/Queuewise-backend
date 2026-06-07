package com.queuewise.app.controller;

import com.queuewise.app.dto.AuthResponse;
import com.queuewise.app.dto.LoginRequest;
import com.queuewise.app.dto.SignupRequest;
import com.queuewise.app.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Auth REST endpoints.
 *
 * @RestController     - shorthand for @Controller + @ResponseBody. Every method's
 *                       return value is serialized straight to JSON.
 * @RequestMapping     - common path prefix for the class
 * @PostMapping        - maps an HTTP POST to a method
 * @RequestBody        - bind the request JSON to a Java object
 * @Valid              - tell Spring to apply the DTO's validation annotations
 *
 * Full URLs after the /api context path:
 *   POST /api/auth/signup
 *   POST /api/auth/login
 */
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Signup & login endpoints")
public class AuthController {

    private final AuthService authService;

    @PostMapping("/signup")
    @Operation(summary = "Register a new user (role = USER)")
    public ResponseEntity<AuthResponse> signup(@Valid @RequestBody SignupRequest request) {
        AuthResponse response = authService.signup(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/login")
    @Operation(summary = "Authenticate and receive a JWT")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }
}

package com.queuewise.app.service;

import com.queuewise.app.dto.AuthResponse;
import com.queuewise.app.dto.LoginRequest;
import com.queuewise.app.dto.SignupRequest;
import com.queuewise.app.entity.Role;
import com.queuewise.app.entity.User;
import com.queuewise.app.exception.BadRequestException;
import com.queuewise.app.repository.UserRepository;
import com.queuewise.app.util.JwtUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Business logic for authentication.
 *
 * @Service          - marks this as a Spring service bean
 * @Transactional    - DB writes happen inside a transaction; if anything throws,
 *                     the transaction rolls back.
 * @Slf4j (Lombok)   - injects a private `log` field for logging.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtUtil jwtUtil;

    /**
     * SIGNUP FLOW:
     *  1. Check email isn't already taken
     *  2. Hash the password using BCrypt
     *  3. Save the user with role = USER
     *  4. Generate a JWT so the client is logged in immediately
     */
    @Transactional
    public AuthResponse signup(SignupRequest request) {
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new BadRequestException("Email is already registered");
        }

        User user = User.builder()
                .name(request.getName())
                .email(request.getEmail())
                .password(passwordEncoder.encode(request.getPassword()))
                .role(Role.USER) // every new signup starts as USER
                .build();

        User saved = userRepository.save(user);
        log.info("Created user id={} email={}", saved.getId(), saved.getEmail());

        String token = jwtUtil.generateToken(saved.getEmail(), saved.getRole().name());
        return toResponse(saved, token);
    }

    /**
     * LOGIN FLOW:
     *  1. Spring's AuthenticationManager validates email + password (uses our
     *     CustomUserDetailsService under the hood). If invalid, it throws
     *     BadCredentialsException → caught by GlobalExceptionHandler → 401.
     *  2. On success, load the user and generate a JWT.
     */
    public AuthResponse login(LoginRequest request) {
        authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(
                        request.getEmail(), request.getPassword()));

        User user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() -> new BadRequestException("User not found"));

        String token = jwtUtil.generateToken(user.getEmail(), user.getRole().name());
        log.info("User logged in: {}", user.getEmail());
        return toResponse(user, token);
    }

    private AuthResponse toResponse(User user, String token) {
        return AuthResponse.builder()
                .token(token)
                .tokenType("Bearer")
                .userId(user.getId())
                .name(user.getName())
                .email(user.getEmail())
                .role(user.getRole())
                .build();
    }
}

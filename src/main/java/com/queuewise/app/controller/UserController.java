package com.queuewise.app.controller;

import com.queuewise.app.entity.Role;
import com.queuewise.app.entity.User;
import com.queuewise.app.exception.ResourceNotFoundException;
import com.queuewise.app.repository.UserRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Minimal user-management endpoint: promote a user to ADMIN.
 *
 * The first admin must be created manually via SQL (chicken-and-egg problem):
 *   UPDATE users SET role = 'ADMIN' WHERE email = 'you@example.com';
 *
 * After that, that admin can promote others through this endpoint.
 */
@RestController
@RequestMapping("/users")
@RequiredArgsConstructor
@Tag(name = "Users", description = "User administration")
public class UserController {

    private final UserRepository userRepository;

    @PatchMapping("/{id}/promote")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Promote a user to ADMIN (ADMIN only)")
    public ResponseEntity<Map<String, Object>> promoteToAdmin(@PathVariable Long id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + id));
        user.setRole(Role.ADMIN);
        userRepository.save(user);
        return ResponseEntity.ok(Map.of(
                "id", user.getId(),
                "email", user.getEmail(),
                "role", user.getRole()));
    }
}

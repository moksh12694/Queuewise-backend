package com.queuewise.app.dto;

import com.queuewise.app.entity.Role;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Response body returned after successful signup or login.
 * Contains the JWT plus minimal user info (NEVER the password hash).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AuthResponse {
    private String token;
    private String tokenType;   // "Bearer"
    private Long userId;
    private String name;
    private String email;
    private Role role;
}

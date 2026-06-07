package com.queuewise.app.entity;

/**
 * Roles available in the system.
 * Used by Spring Security to authorize endpoints with @PreAuthorize("hasRole('ADMIN')")
 *
 * IMPORTANT: When Spring Security sees a role string, it expects either:
 *   - "ROLE_ADMIN"  (a GrantedAuthority)
 *   - "ADMIN"       (used with hasRole(), which auto-prepends "ROLE_")
 * We'll handle the "ROLE_" prefix in CustomUserDetailsService.
 */
public enum Role {
    USER,
    ADMIN
}

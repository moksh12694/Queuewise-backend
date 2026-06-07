package com.queuewise.app.security;

import com.queuewise.app.entity.User;
import com.queuewise.app.exception.ResourceNotFoundException;
import com.queuewise.app.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

/**
 * Looks up the currently authenticated User from the SecurityContext.
 * Used by services that need to know "who is making this request" — e.g.,
 * the token service tags new tokens with the user's id.
 *
 * The JwtAuthenticationFilter has already populated SecurityContextHolder
 * with a UserDetails representing the email.
 */
@Component
@RequiredArgsConstructor
public class AuthenticatedUserProvider {

    private final UserRepository userRepository;

    public User getCurrentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            throw new IllegalStateException("No authenticated user in security context");
        }
        Object principal = auth.getPrincipal();
        String email = (principal instanceof UserDetails ud) ? ud.getUsername() : principal.toString();
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("Authenticated user not found: " + email));
    }
}

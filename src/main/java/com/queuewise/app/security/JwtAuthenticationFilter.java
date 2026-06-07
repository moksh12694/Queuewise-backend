package com.queuewise.app.security;

import com.queuewise.app.util.JwtUtil;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Reads the "Authorization: Bearer <jwt>" header on every request.
 * If the JWT is valid, this filter installs an Authentication object into the
 * SecurityContext so the rest of Spring Security (and @PreAuthorize) treats
 * the request as logged-in.
 *
 * Flow:
 *   1. Pull header → strip "Bearer " prefix → get raw JWT string
 *   2. Extract the email (subject) from the JWT
 *   3. Load that user from DB via CustomUserDetailsService
 *   4. Validate signature & expiration via JwtUtil.isTokenValid()
 *   5. Build a UsernamePasswordAuthenticationToken with the user's authorities
 *   6. Place it in SecurityContextHolder so downstream code sees "authenticated"
 *   7. Continue the filter chain
 */
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;
    private final CustomUserDetailsService userDetailsService;

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain) throws ServletException, IOException {

        final String authHeader = request.getHeader("Authorization");

        // No token? Let the request continue — downstream Security rules decide
        // whether the endpoint requires authentication.
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        final String jwt = authHeader.substring(7); // strip "Bearer "
        final String email;

        try {
            email = jwtUtil.extractEmail(jwt);
        } catch (Exception e) {
            // Malformed/expired token — skip auth, downstream will reject if needed.
            filterChain.doFilter(request, response);
            return;
        }

        // If we have an email AND nobody is currently authenticated in this request:
        if (email != null && SecurityContextHolder.getContext().getAuthentication() == null) {
            UserDetails userDetails = userDetailsService.loadUserByUsername(email);

            if (jwtUtil.isTokenValid(jwt, userDetails.getUsername())) {
                UsernamePasswordAuthenticationToken authToken =
                        new UsernamePasswordAuthenticationToken(
                                userDetails,
                                null,
                                userDetails.getAuthorities());

                authToken.setDetails(
                        new WebAuthenticationDetailsSource().buildDetails(request));

                SecurityContextHolder.getContext().setAuthentication(authToken);
            }
        }

        filterChain.doFilter(request, response);
    }
}

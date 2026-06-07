package com.queuewise.app.config;

import com.queuewise.app.security.JwtAuthenticationFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Configures Spring Security.
 *
 * Key decisions:
 *  - Stateless API: no HTTP sessions, no CSRF (we use JWT)
 *  - Public endpoints: /auth/**, swagger, h2-console (if any)
 *  - All other endpoints require authentication
 *  - The JwtAuthenticationFilter runs BEFORE the username/password filter
 *
 * @EnableMethodSecurity activates @PreAuthorize/@PostAuthorize on controllers.
 */
@Configuration
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    /**
     * The SecurityFilterChain bean replaces the old WebSecurityConfigurerAdapter
     * (deprecated in Spring Security 5.7+). It defines which requests are allowed
     * without authentication and where our JWT filter goes in the chain.
     */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            // CSRF protection is only needed for browser-form apps where the browser
            // automatically attaches cookies. JWT APIs are stateless → disable.
            .csrf(AbstractHttpConfigurer::disable)

            // We don't create HTTP sessions; each request must carry its own JWT.
            .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))

            .authorizeHttpRequests(auth -> auth
                // public endpoints
                .requestMatchers(
                    "/auth/**",
                    "/v3/api-docs/**",
                    "/swagger-ui/**",
                    "/swagger-ui.html"
                ).permitAll()

                // everything else needs a valid JWT
                .anyRequest().authenticated()
            )

            // Plug our JWT filter in BEFORE the standard username/password filter.
            // This way, by the time any built-in auth handler runs, our filter has
            // already populated SecurityContextHolder if a valid JWT was present.
            .addFilterBefore(jwtAuthenticationFilter,
                             UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    /**
     * BCrypt is the industry-standard password hashing algorithm.
     * It auto-generates a random salt per hash, so two users with the same password
     * still produce different hashes.
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * Exposes AuthenticationManager as a bean so we can @Autowire it into AuthService
     * to perform login authentication.
     */
    @Bean
    public AuthenticationManager authenticationManager(
            AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }
}

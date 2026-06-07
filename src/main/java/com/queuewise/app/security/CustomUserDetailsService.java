package com.queuewise.app.security;

import com.queuewise.app.entity.User;
import com.queuewise.app.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Bridges our domain User <-> Spring Security's UserDetails contract.
 *
 * Spring Security uses UserDetailsService internally during authentication —
 * given a "username" (we use email), produce a UserDetails it can compare against.
 *
 * @RequiredArgsConstructor (Lombok) generates a constructor that takes every
 * final field — making UserRepository injection a one-liner.
 */
@Service
@RequiredArgsConstructor
public class CustomUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new UsernameNotFoundException(
                        "User not found with email: " + email));

        // Note the "ROLE_" prefix — Spring Security's hasRole("ADMIN") expects "ROLE_ADMIN"
        // as the actual granted authority string.
        return new org.springframework.security.core.userdetails.User(
                user.getEmail(),
                user.getPassword(),
                List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()))
        );
    }
}

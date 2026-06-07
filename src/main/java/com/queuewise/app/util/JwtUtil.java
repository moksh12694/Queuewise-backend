package com.queuewise.app.util;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * Centralized JWT helper. Knows how to create, parse, and validate tokens.
 *
 * @Component  - register this class as a Spring bean so we can @Autowire it elsewhere.
 * @Value      - inject values from application.properties into fields.
 */
@Component
public class JwtUtil {

    private final SecretKey signingKey;
    private final long expirationMs;

    /**
     * Spring injects the secret and expiration from application.properties via
     * constructor parameters annotated with @Value. Constructor injection is preferred
     * over field injection — it makes the dependencies explicit and helps testing.
     */
    public JwtUtil(
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.expiration-ms}") long expirationMs) {
        // Convert the secret string to a SecretKey suitable for HS256.
        // The secret must be at least 32 bytes; we use UTF-8 bytes directly.
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = expirationMs;
    }

    /**
     * Builds a JWT with the user's email as the subject and role as a custom claim.
     * The token is signed with our secret key so the server can later verify it.
     */
    public String generateToken(String email, String role) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("role", role);

        Date now = new Date();
        Date expiry = new Date(now.getTime() + expirationMs);

        return Jwts.builder()
                .claims(claims)
                .subject(email)        // "sub" — identifies the principal
                .issuedAt(now)         // "iat"
                .expiration(expiry)    // "exp"
                .signWith(signingKey)
                .compact();
    }

    /** Convenience: pull the email (subject) out of a token. */
    public String extractEmail(String token) {
        return extractClaim(token, Claims::getSubject);
    }

    /** Convenience: pull the role claim out of a token. */
    public String extractRole(String token) {
        return extractClaim(token, claims -> claims.get("role", String.class));
    }

    /** Returns true if the token's signature is valid AND it hasn't expired. */
    public boolean isTokenValid(String token, String expectedEmail) {
        try {
            String email = extractEmail(token);
            Date expiration = extractClaim(token, Claims::getExpiration);
            return email.equals(expectedEmail) && expiration.after(new Date());
        } catch (Exception e) {
            // Any exception (signature mismatch, malformed, expired, etc.) means invalid.
            return false;
        }
    }

    /**
     * Generic claim extractor. Verifies the signature as a side-effect of parsing.
     * If anyone tampered with the token, parser throws SignatureException.
     */
    private <T> T extractClaim(String token, Function<Claims, T> resolver) {
        Claims claims = Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
        return resolver.apply(claims);
    }
}

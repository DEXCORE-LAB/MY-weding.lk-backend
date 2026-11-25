package com.startmywedding.common.security;

import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;

import javax.crypto.SecretKey;

import org.springframework.stereotype.Service;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

/**
 * Creates and validates JWT access tokens.
 */
@Service
public class JwtService {

    private static final String ISSUER = "start-my-wedding";
    private static final String EMAIL_CLAIM = "email";
    private static final String ROLE_CLAIM = "role";

    private final SecretKey signingKey;
    private final Duration accessTokenExpiration;

    public JwtService(JwtProperties properties) {
        if (properties.secret() == null || properties.secret().isBlank()) {
            throw new IllegalStateException("jwt.secret is not set. Add JWT_SECRET to your .env file.");
        }
        // Throws WeakKeyException if the secret is shorter than 256 bits.
        this.signingKey = Keys.hmacShaKeyFor(Decoders.BASE64.decode(properties.secret()));
        this.accessTokenExpiration = properties.accessTokenExpiration();
    }

    // Used for "expiresIn" in login and refresh responses.
    public Duration getAccessTokenExpiration() {
        return accessTokenExpiration;
    }

    public String generateAccessToken(Long userId, String email, Role role) {
        Instant now = Instant.now();
        return Jwts.builder()
                .issuer(ISSUER)
                .subject(String.valueOf(userId))
                .claim(EMAIL_CLAIM, email)
                .claim(ROLE_CLAIM, role.name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(accessTokenExpiration)))
                .signWith(signingKey)
                .compact();
    }

    /**
     * Returns the user if the token is valid, otherwise empty (bad signature, expired, malformed...).
     */
    public Optional<AuthenticatedUser> parse(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(signingKey)
                    .requireIssuer(ISSUER)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            String subject = claims.getSubject();
            String role = claims.get(ROLE_CLAIM, String.class);
            if (subject == null || role == null) {
                return Optional.empty();
            }
            return Optional.of(new AuthenticatedUser(
                    Long.valueOf(subject),
                    claims.get(EMAIL_CLAIM, String.class),
                    Role.valueOf(role)));
        } catch (JwtException | IllegalArgumentException ex) {
            // IllegalArgumentException also covers a bad user id or unknown role.
            return Optional.empty();
        }
    }
}

package com.startmywedding.modules.auth.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.UnauthorizedException;
import com.startmywedding.modules.auth.config.AuthProperties;
import com.startmywedding.modules.auth.entity.RefreshToken;
import com.startmywedding.modules.auth.repository.RefreshTokenRepository;

/**
 * Creates, rotates and revokes refresh tokens. The raw token only exists in the cookie.
 */
@Service
public class RefreshTokenService {

    public static final String INVALID_REFRESH_TOKEN = "Invalid or expired refresh token";

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenService.class);
    private static final int TOKEN_BYTES = 32;

    private final RefreshTokenRepository repository;
    private final AuthProperties properties;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();

    // Spring uses this one; the Clock constructor below is for tests.
    @Autowired
    public RefreshTokenService(RefreshTokenRepository repository, AuthProperties properties) {
        this(repository, properties, Clock.systemUTC());
    }

    // Tests pass their own clock.
    RefreshTokenService(RefreshTokenRepository repository, AuthProperties properties, Clock clock) {
        this.repository = repository;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Makes a new token for the user and returns the raw value (for the cookie).
     */
    @Transactional
    public String create(Long userId) {
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        RefreshToken token = new RefreshToken();
        token.setUserId(userId);
        token.setTokenHash(hash(rawToken));
        token.setExpiresAt(clock.instant().plus(properties.refreshTokenExpiration()));
        repository.save(token);
        return rawToken;
    }

    /**
     * Checks the token, revokes it (rotation) and returns its user id.
     * A token that was already revoked means it was copied: all of that user's tokens are revoked.
     */
    // No rollback, so the revokes stay saved even when we answer 401.
    @Transactional(noRollbackFor = UnauthorizedException.class)
    public Long consume(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new UnauthorizedException(INVALID_REFRESH_TOKEN);
        }
        RefreshToken token = repository.findByTokenHash(hash(rawToken))
                .orElseThrow(() -> new UnauthorizedException(INVALID_REFRESH_TOKEN));

        if (token.isRevoked()) {
            int revoked = repository.revokeAllByUserId(token.getUserId(), clock.instant());
            log.warn("Revoked refresh token reused for user {}; revoked {} active token(s)", token.getUserId(), revoked);
            throw new UnauthorizedException(INVALID_REFRESH_TOKEN);
        }
        if (token.isExpired(clock.instant())) {
            throw new UnauthorizedException(INVALID_REFRESH_TOKEN);
        }

        token.setRevoked(true);
        repository.save(token);
        return token.getUserId();
    }

    /**
     * Logout: revokes the token if it exists. Unknown or already revoked tokens are ignored.
     */
    @Transactional
    public void revoke(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return;
        }
        repository.findByTokenHash(hash(rawToken))
                .filter(token -> !token.isRevoked())
                .ifPresent(token -> {
                    token.setRevoked(true);
                    repository.save(token);
                });
    }

    @Transactional
    public void revokeAllForUser(Long userId) {
        repository.revokeAllByUserId(userId, clock.instant());
    }

    static String hash(String rawToken) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            // Every Java runtime has SHA-256.
            throw new IllegalStateException(ex);
        }
    }
}

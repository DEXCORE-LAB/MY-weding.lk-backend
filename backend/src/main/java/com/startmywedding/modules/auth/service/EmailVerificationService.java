package com.startmywedding.modules.auth.service;

import java.time.Clock;
import java.time.Instant;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.modules.auth.config.AuthProperties;
import com.startmywedding.modules.auth.entity.EmailVerificationToken;
import com.startmywedding.modules.auth.repository.EmailVerificationTokenRepository;

/**
 * Creates email verification tokens (checking them comes with the verify endpoint).
 * The raw token only exists in the email link.
 */
@Service
public class EmailVerificationService {

    private final EmailVerificationTokenRepository repository;
    private final AuthProperties properties;
    private final Clock clock;

    // Spring uses this one; the Clock constructor below is for tests
    @Autowired
    public EmailVerificationService(EmailVerificationTokenRepository repository, AuthProperties properties) {
        this(repository, properties, Clock.systemUTC());
    }

    EmailVerificationService(EmailVerificationTokenRepository repository, AuthProperties properties, Clock clock) {
        this.repository = repository;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Closes the user's older links and returns a new raw token (for the email only).
     */
    @Transactional
    public String createToken(Long userId) {
        Instant now = clock.instant();
        repository.markAllUnusedAsUsed(userId, now);

        String rawToken = TokenGenerator.newToken();
        EmailVerificationToken token = new EmailVerificationToken();
        token.setUserId(userId);
        token.setTokenHash(TokenGenerator.sha256Hex(rawToken));
        token.setExpiresAt(now.plus(properties.emailVerificationTokenExpiration()));
        repository.save(token);
        return rawToken;
    }
}

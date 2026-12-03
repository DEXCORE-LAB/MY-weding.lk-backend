package com.startmywedding.modules.auth.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.modules.auth.config.AuthProperties;
import com.startmywedding.modules.auth.entity.EmailVerificationToken;
import com.startmywedding.modules.auth.repository.EmailVerificationTokenRepository;

/**
 * Creates and checks email verification tokens. The raw token only exists in the email link.
 */
@Service
public class EmailVerificationService {

    // Same message for unknown, expired and used links, so they can't be told apart
    public static final String INVALID_VERIFICATION_LINK = "This verification link is invalid or has expired";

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

    /**
     * Whose link is this? Also answers for used or expired links (empty only for unknown ones).
     */
    @Transactional(readOnly = true)
    public Optional<Long> findUserId(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return Optional.empty();
        }
        return repository.findByTokenHash(TokenGenerator.sha256Hex(rawToken)).map(EmailVerificationToken::getUserId);
    }

    /**
     * Checks the token, marks it used (and the user's other open links) and returns the user id.
     * Throws 400 for unknown, expired or already used tokens.
     */
    @Transactional
    public Long consume(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new BadRequestException(INVALID_VERIFICATION_LINK);
        }
        EmailVerificationToken token = repository.findByTokenHash(TokenGenerator.sha256Hex(rawToken))
                .orElseThrow(() -> new BadRequestException(INVALID_VERIFICATION_LINK));

        Instant now = clock.instant();
        if (token.isUsed() || token.isExpired(now)) {
            throw new BadRequestException(INVALID_VERIFICATION_LINK);
        }
        // 0 rows = someone used it between our read and now
        if (repository.markUsed(token.getId(), now) == 0) {
            throw new BadRequestException(INVALID_VERIFICATION_LINK);
        }
        repository.markAllUnusedAsUsed(token.getUserId(), now);
        return token.getUserId();
    }
}

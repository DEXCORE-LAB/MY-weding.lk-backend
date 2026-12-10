package com.startmywedding.modules.auth.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.modules.auth.config.AuthProperties;
import com.startmywedding.modules.auth.entity.VendorApplicationToken;
import com.startmywedding.modules.auth.repository.VendorApplicationTokenRepository;

/**
 * One-time tokens for the vendor application form (SMW-90). The raw token is only in the
 * verify-email answer; the database keeps its SHA-256. Never log the token.
 * Other modules use VendorApplicationService, not this class.
 */
@Service
public class VendorApplicationTokenService {

    private final VendorApplicationTokenRepository repository;
    private final AuthProperties properties;
    private final Clock clock;

    // Spring uses this one; the Clock constructor below is for tests
    @Autowired
    public VendorApplicationTokenService(VendorApplicationTokenRepository repository, AuthProperties properties) {
        this(repository, properties, Clock.systemUTC());
    }

    VendorApplicationTokenService(VendorApplicationTokenRepository repository, AuthProperties properties,
            Clock clock) {
        this.repository = repository;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Closes the vendor's older tokens and returns a new raw token: one open token per vendor.
     */
    @Transactional
    public String createToken(Long userId) {
        Instant now = clock.instant();
        repository.markAllUnusedAsUsed(userId, now);

        String rawToken = TokenGenerator.newToken();
        VendorApplicationToken token = new VendorApplicationToken();
        token.setUserId(userId);
        token.setTokenHash(TokenGenerator.sha256Hex(rawToken));
        token.setExpiresAt(now.plus(properties.vendorApplicationTokenExpiration()));
        repository.save(token);
        return rawToken;
    }

    /**
     * The user id of an open token (not used, not expired). Changes nothing.
     */
    @Transactional(readOnly = true)
    public Optional<Long> findOpenUserId(String rawToken) {
        return findOpen(rawToken).map(VendorApplicationToken::getUserId);
    }

    /**
     * Marks the token used and returns its user id; empty if it isn't open (also when a
     * parallel request used it first). Joins the caller's transaction, so a rollback reopens it.
     */
    @Transactional
    public Optional<Long> consume(String rawToken) {
        Optional<VendorApplicationToken> open = findOpen(rawToken);
        if (open.isEmpty()) {
            return Optional.empty();
        }
        VendorApplicationToken token = open.get();
        // 0 rows = someone used it between our read and now
        if (repository.markUsed(token.getId(), clock.instant()) == 0) {
            return Optional.empty();
        }
        return Optional.of(token.getUserId());
    }

    // On re-apply: an old token must never outlive a new registration
    @Transactional
    public void closeAll(Long userId) {
        repository.markAllUnusedAsUsed(userId, clock.instant());
    }

    public long expiresInSeconds() {
        return properties.vendorApplicationTokenExpiration().toSeconds();
    }

    private Optional<VendorApplicationToken> findOpen(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return Optional.empty();
        }
        Instant now = clock.instant();
        return repository.findByTokenHash(TokenGenerator.sha256Hex(rawToken.trim()))
                .filter(token -> !token.isUsed() && !token.isExpired(now));
    }
}

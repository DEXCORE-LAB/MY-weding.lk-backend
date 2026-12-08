package com.startmywedding.modules.auth.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.modules.auth.config.AuthProperties;
import com.startmywedding.modules.auth.entity.EmailVerificationToken;
import com.startmywedding.modules.auth.repository.EmailVerificationTokenRepository;
import com.startmywedding.modules.user.service.UserService;

/**
 * 6-digit email verification codes (SMW-89). The raw code only exists in the email.
 * Never log the code.
 */
@Service
public class EmailVerificationService {

    // Old SMW-51 link message; goes away with the link methods in SMW-89 Step 4
    public static final String INVALID_VERIFICATION_LINK = "This verification link is invalid or has expired";

    /**
     * What happened to a code check. The caller turns INVALID / LOCKED into a 400 AFTER this
     * method's transaction has committed, so the counted try is never rolled back.
     */
    public enum VerifyResult {
        VERIFIED,
        // Wrong, expired, or no open code
        INVALID,
        // Max tries reached: only a new code helps
        LOCKED
    }

    private final EmailVerificationTokenRepository repository;
    private final AuthProperties properties;
    private final UserService userService;
    private final VerificationCodeHasher hasher;
    private final Clock clock;

    // Spring uses this one; the Clock constructor below is for tests
    @Autowired
    public EmailVerificationService(EmailVerificationTokenRepository repository, AuthProperties properties,
            UserService userService) {
        this(repository, properties, userService, Clock.systemUTC());
    }

    EmailVerificationService(EmailVerificationTokenRepository repository, AuthProperties properties,
            UserService userService, Clock clock) {
        this.repository = repository;
        this.properties = properties;
        this.userService = userService;
        // A missing or short secret stops the app here, at startup
        this.hasher = new VerificationCodeHasher(properties.emailVerificationCodeSecret());
        this.clock = clock;
    }

    /**
     * Closes the user's older codes and returns a new 6-digit code (for the email only).
     */
    @Transactional
    public String createCode(Long userId) {
        Instant now = clock.instant();
        // First, or the new code would be closed too
        repository.markAllUnusedAsUsed(userId, now);

        String code = hasher.newCode();
        EmailVerificationToken token = new EmailVerificationToken();
        token.setUserId(userId);
        token.setCodeHash(hasher.hash(userId, code));
        token.setExpiresAt(now.plus(properties.emailVerificationCodeExpiration()));
        repository.save(token);
        return code;
    }

    /**
     * Checks the user's open code. Never throws for a wrong code: it returns a result,
     * so the counted try commits with this transaction.
     * The correct code is marked used and the user verified in the same transaction.
     */
    @Transactional
    public VerifyResult verify(Long userId, String code) {
        Instant now = clock.instant();
        int maxAttempts = properties.emailVerificationMaxAttempts();

        Optional<EmailVerificationToken> open = repository.findFirstByUserIdAndUsedAtIsNullOrderByIdDesc(userId);
        if (open.isEmpty() || open.get().isExpired(now)) {
            return VerifyResult.INVALID;
        }
        EmailVerificationToken token = open.get();
        if (token.isLocked(maxAttempts)) {
            return VerifyResult.LOCKED;
        }

        // Count the try before comparing, so parallel guesses can't get past the max
        if (repository.recordAttempt(token.getId(), maxAttempts, now) == 0) {
            // A parallel request used or locked it after our read
            return repository.findById(token.getId())
                    .filter(t -> !t.isUsed() && t.isLocked(maxAttempts))
                    .map(t -> VerifyResult.LOCKED)
                    .orElse(VerifyResult.INVALID);
        }

        if (!hasher.matches(userId, code, token.getCodeHash())) {
            // This was the last allowed try: say so now (PM decision)
            return token.getAttempts() + 1 >= maxAttempts ? VerifyResult.LOCKED : VerifyResult.INVALID;
        }
        // 0 rows = a parallel request with the right code got there first
        if (repository.markUsed(token.getId(), now) == 0) {
            return VerifyResult.INVALID;
        }
        userService.markEmailVerified(userId);
        return VerifyResult.VERIFIED;
    }

    /**
     * Seconds until the user may get a new code (0 = now), counted from their newest code.
     * Rounded up, so the user never retries one second too early.
     */
    @Transactional(readOnly = true)
    public long secondsUntilResendAllowed(Long userId) {
        Instant now = clock.instant();
        return repository.findFirstByUserIdOrderByIdDesc(userId)
                .map(last -> {
                    Instant allowedAt = last.getCreatedAt().plus(properties.emailVerificationResendCooldown());
                    long millisLeft = Duration.between(now, allowedAt).toMillis();
                    return millisLeft <= 0 ? 0L : (millisLeft + 999) / 1000;
                })
                .orElse(0L);
    }

    // ---- Old SMW-51 link methods, still used by AuthService until SMW-89 Step 4 ----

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
        token.setCodeHash(TokenGenerator.sha256Hex(rawToken));
        token.setExpiresAt(now.plus(properties.emailVerificationCodeExpiration()));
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
        return repository.findByCodeHash(TokenGenerator.sha256Hex(rawToken)).map(EmailVerificationToken::getUserId);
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
        EmailVerificationToken token = repository.findByCodeHash(TokenGenerator.sha256Hex(rawToken))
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

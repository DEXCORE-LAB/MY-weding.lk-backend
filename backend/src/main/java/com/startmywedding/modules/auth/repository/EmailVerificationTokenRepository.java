package com.startmywedding.modules.auth.repository;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.startmywedding.modules.auth.entity.EmailVerificationToken;

public interface EmailVerificationTokenRepository extends JpaRepository<EmailVerificationToken, Long> {

    // Old SMW-51 link lookup, still used until the endpoints switch to codes (SMW-89 Step 4)
    Optional<EmailVerificationToken> findByCodeHash(String codeHash);

    // The user's open code (not used or replaced). There is at most one.
    Optional<EmailVerificationToken> findFirstByUserIdAndUsedAtIsNullOrderByIdDesc(Long userId);

    // The user's newest code, used or not: its created_at drives the resend cooldown.
    Optional<EmailVerificationToken> findFirstByUserIdOrderByIdDesc(Long userId);

    // Counts one try in a single update, so parallel guesses can't get past the max.
    // Returns 0 if the code is already used or locked.
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update EmailVerificationToken t set t.attempts = t.attempts + 1, t.updatedAt = :now
            where t.id = :id and t.usedAt is null and t.attempts < :maxAttempts
            """)
    int recordAttempt(@Param("id") Long id, @Param("maxAttempts") int maxAttempts, @Param("now") Instant now);

    // Single use: only succeeds (returns 1) if nobody used the code first, even with two tries at once.
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update EmailVerificationToken t set t.usedAt = :now, t.updatedAt = :now where t.id = :id and t.usedAt is null")
    int markUsed(@Param("id") Long id, @Param("now") Instant now);

    // Closes the user's other open codes: on resend and after a successful verification.
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update EmailVerificationToken t set t.usedAt = :now, t.updatedAt = :now where t.userId = :userId and t.usedAt is null")
    int markAllUnusedAsUsed(@Param("userId") Long userId, @Param("now") Instant now);
}

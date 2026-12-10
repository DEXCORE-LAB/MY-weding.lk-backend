package com.startmywedding.modules.auth.repository;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.startmywedding.modules.auth.entity.VendorApplicationToken;

public interface VendorApplicationTokenRepository extends JpaRepository<VendorApplicationToken, Long> {

    Optional<VendorApplicationToken> findByTokenHash(String tokenHash);

    // Single use: only succeeds (returns 1) if nobody used the token first, even with two submits at once.
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update VendorApplicationToken t set t.usedAt = :now, t.updatedAt = :now where t.id = :id and t.usedAt is null")
    int markUsed(@Param("id") Long id, @Param("now") Instant now);

    // Closes the user's open tokens: when a new one is made and on re-apply.
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update VendorApplicationToken t set t.usedAt = :now, t.updatedAt = :now where t.userId = :userId and t.usedAt is null")
    int markAllUnusedAsUsed(@Param("userId") Long userId, @Param("now") Instant now);
}

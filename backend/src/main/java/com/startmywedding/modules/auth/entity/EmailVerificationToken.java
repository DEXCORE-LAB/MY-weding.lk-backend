package com.startmywedding.modules.auth.entity;

import java.time.Instant;

import com.startmywedding.common.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * One 6-digit email verification code (SMW-89). The table keeps its old name from SMW-51.
 * Created by V202612032341, changed to codes by V202612081200.
 */
@Getter
@Setter
@Entity
@Table(name = "email_verification_token")
public class EmailVerificationToken extends BaseEntity {

    // Plain id, not a User link: modules don't share entities. The FK is in the database.
    @Column(name = "user_id", nullable = false)
    private Long userId;

    // HMAC-SHA256 of user id + code as 64 hex characters. Not unique: codes can repeat.
    @Column(name = "code_hash", nullable = false, length = 64)
    private String codeHash;

    // Tries made on this code (right or wrong); locked at the max.
    @Column(name = "attempts", nullable = false)
    private int attempts;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    // Null until the code is used or replaced by a newer one.
    @Column(name = "used_at")
    private Instant usedAt;

    public boolean isExpired(Instant now) {
        return !expiresAt.isAfter(now);
    }

    public boolean isUsed() {
        return usedAt != null;
    }

    public boolean isLocked(int maxAttempts) {
        return attempts >= maxAttempts;
    }
}

package com.startmywedding.modules.auth.entity;

import java.time.Instant;

import com.startmywedding.common.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

/**
 * One vendor application token (SMW-90). Table created by V202612091300__auth_create_vendor_application_token_table.sql.
 */
@Getter
@Setter
@Entity
@Table(name = "vendor_application_token",
        uniqueConstraints = @UniqueConstraint(name = "uk_vendor_application_token_token_hash", columnNames = "token_hash"))
public class VendorApplicationToken extends BaseEntity {

    // Plain id, not a User link: modules don't share entities. The FK is in the database.
    @Column(name = "user_id", nullable = false)
    private Long userId;

    // SHA-256 of the token as 64 hex characters.
    @Column(name = "token_hash", nullable = false, length = 64)
    private String tokenHash;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    // Null until the application is submitted, or a newer token / re-apply replaces it.
    @Column(name = "used_at")
    private Instant usedAt;

    public boolean isExpired(Instant now) {
        return !expiresAt.isAfter(now);
    }

    public boolean isUsed() {
        return usedAt != null;
    }
}

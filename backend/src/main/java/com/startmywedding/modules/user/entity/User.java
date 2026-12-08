package com.startmywedding.modules.user.entity;

import java.util.Locale;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.startmywedding.common.entity.BaseEntity;
import com.startmywedding.common.security.Role;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

/**
 * A user account of any role. Table created by V202611251533__user_create_users_table.sql.
 */
@Getter
@Setter
@Entity
@Table(name = "users", uniqueConstraints = @UniqueConstraint(name = "uk_users_email", columnNames = "email"))
public class User extends BaseEntity {

    // Always stored trimmed and lowercase, see setEmail.
    @Column(name = "email", nullable = false, length = 255)
    private String email;

    // BCrypt hash, never the raw password.
    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    // VARCHAR, not a MySQL ENUM, so new values don't need an ALTER.
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "role", nullable = false, length = 20)
    private Role role;

    @Column(name = "full_name", nullable = false, length = 100)
    private String fullName;

    // Optional for now.
    @Column(name = "phone", length = 20)
    private String phone;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 20)
    private UserStatus status = UserStatus.ACTIVE;

    // Set by the 6-digit email code (SMW-89). Login doesn't require it yet.
    @Column(name = "email_verified", nullable = false)
    private boolean emailVerified = false;

    public void setEmail(String email) {
        this.email = email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }
}

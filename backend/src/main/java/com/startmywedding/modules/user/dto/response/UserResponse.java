package com.startmywedding.modules.user.dto.response;

import java.time.Instant;

import com.startmywedding.common.security.Role;

/**
 * Public view of a user. Never contains the password hash.
 */
public record UserResponse(
        Long id,
        String email,
        Role role,
        String fullName,
        String phone,
        String status,
        boolean emailVerified,
        Instant createdAt) {
}

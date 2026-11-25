package com.startmywedding.modules.user.dto;

import com.startmywedding.common.security.Role;

/**
 * Login data for the auth module only (has the password hash). Never return it from a controller.
 */
public record UserAccount(
        Long id,
        String email,
        String passwordHash,
        Role role,
        String fullName,
        boolean active) {
}

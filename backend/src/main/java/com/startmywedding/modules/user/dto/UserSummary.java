package com.startmywedding.modules.user.dto;

import com.startmywedding.common.security.Role;

/**
 * Name and role only, for lists in other modules. Never add the password, phone or email here.
 */
public record UserSummary(Long id, String fullName, Role role) {
}

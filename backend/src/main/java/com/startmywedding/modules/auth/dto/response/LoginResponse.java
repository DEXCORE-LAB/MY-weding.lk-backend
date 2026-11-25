package com.startmywedding.modules.auth.dto.response;

import com.startmywedding.common.security.Role;

/**
 * Login result. The refresh token is NOT here, it goes in the httpOnly cookie.
 */
public record LoginResponse(String accessToken, long expiresIn, LoggedInUser user) {

    public record LoggedInUser(Long id, String email, Role role, String fullName) {
    }
}

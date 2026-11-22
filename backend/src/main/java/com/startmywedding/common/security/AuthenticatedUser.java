package com.startmywedding.common.security;

/**
 * The logged-in user taken from a valid access token.
 * Use it in controllers with {@code @AuthenticationPrincipal AuthenticatedUser user}.
 */
public record AuthenticatedUser(Long id, String email, Role role) {
}

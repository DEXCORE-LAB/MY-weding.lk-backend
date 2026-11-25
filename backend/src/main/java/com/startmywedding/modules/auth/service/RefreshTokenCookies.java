package com.startmywedding.modules.auth.service;

import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import com.startmywedding.modules.auth.config.AuthProperties;

/**
 * Builds the httpOnly refresh token cookie.
 */
@Component
public class RefreshTokenCookies {

    public static final String NAME = "refresh_token";

    // Only sent to the auth endpoints, never to the rest of the API.
    private static final String PATH = "/api/v1/auth";

    private final AuthProperties properties;

    public RefreshTokenCookies(AuthProperties properties) {
        this.properties = properties;
    }

    public ResponseCookie create(String rawToken) {
        return base(rawToken).maxAge(properties.refreshTokenExpiration()).build();
    }

    // Same name and path with max-age 0 makes the browser delete it.
    public ResponseCookie clear() {
        return base("").maxAge(0).build();
    }

    private ResponseCookie.ResponseCookieBuilder base(String value) {
        return ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(properties.refreshCookieSecure())
                .sameSite("Lax")
                .path(PATH);
    }
}

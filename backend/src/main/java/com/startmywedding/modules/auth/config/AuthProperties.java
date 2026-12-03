package com.startmywedding.modules.auth.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Refresh token, password reset and email verification settings (app.auth.*).
 */
@ConfigurationProperties(prefix = "app.auth")
public record AuthProperties(Duration refreshTokenExpiration, boolean refreshCookieSecure,
        Duration passwordResetTokenExpiration, Duration emailVerificationTokenExpiration) {
}

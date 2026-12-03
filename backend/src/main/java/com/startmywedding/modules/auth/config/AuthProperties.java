package com.startmywedding.modules.auth.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Refresh token and password reset settings from application.properties (app.auth.*).
 */
@ConfigurationProperties(prefix = "app.auth")
public record AuthProperties(Duration refreshTokenExpiration, boolean refreshCookieSecure,
        Duration passwordResetTokenExpiration) {
}

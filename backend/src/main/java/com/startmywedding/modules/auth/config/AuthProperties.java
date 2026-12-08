package com.startmywedding.modules.auth.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Refresh token, password reset and email verification code settings (app.auth.*).
 */
@ConfigurationProperties(prefix = "app.auth")
public record AuthProperties(
        Duration refreshTokenExpiration,
        boolean refreshCookieSecure,
        Duration passwordResetTokenExpiration,
        // SMW-89: 6-digit email verification codes
        Duration emailVerificationCodeExpiration,
        int emailVerificationMaxAttempts,
        Duration emailVerificationResendCooldown,
        // Base64 HMAC key for code hashes, from EMAIL_VERIFICATION_CODE_SECRET
        String emailVerificationCodeSecret) {

    // A record prints every field by default; the secret must never end up in a log
    @Override
    public String toString() {
        return "AuthProperties[refreshTokenExpiration=" + refreshTokenExpiration
                + ", refreshCookieSecure=" + refreshCookieSecure
                + ", passwordResetTokenExpiration=" + passwordResetTokenExpiration
                + ", emailVerificationCodeExpiration=" + emailVerificationCodeExpiration
                + ", emailVerificationMaxAttempts=" + emailVerificationMaxAttempts
                + ", emailVerificationResendCooldown=" + emailVerificationResendCooldown
                + ", emailVerificationCodeSecret=***]";
    }
}

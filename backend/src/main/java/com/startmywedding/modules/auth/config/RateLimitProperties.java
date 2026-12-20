package com.startmywedding.modules.auth.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import com.startmywedding.modules.auth.ratelimit.RateLimitSpec;

/**
 * Rate limits for the public auth endpoints (SMW-106), app.rate-limit.*.
 * Every endpoint needs an ip limit; email is only for bodies that have an email.
 * A missing or bad value stops the app at startup.
 */
@ConfigurationProperties(prefix = "app.rate-limit")
public record RateLimitProperties(
        boolean enabled,
        EndpointLimits login,
        EndpointLimits registerCouple,
        EndpointLimits registerVendor,
        EndpointLimits verifyEmail,
        EndpointLimits resendVerification,
        EndpointLimits forgotPassword,
        EndpointLimits resetPassword) {

    public RateLimitProperties {
        requireWithEmail(login, "login");
        requireWithEmail(registerCouple, "register-couple");
        requireWithEmail(registerVendor, "register-vendor");
        requireWithEmail(verifyEmail, "verify-email");
        requireWithEmail(resendVerification, "resend-verification");
        requireWithEmail(forgotPassword, "forgot-password");
        requireIp(resetPassword, "reset-password");
    }

    // ip is required; email is null when the body has no email
    public record EndpointLimits(RateLimitSpec ip, RateLimitSpec email) {
    }

    private static void requireWithEmail(EndpointLimits limits, String name) {
        requireIp(limits, name);
        if (limits.email() == null) {
            throw missing(name + ".email");
        }
    }

    private static void requireIp(EndpointLimits limits, String name) {
        if (limits == null || limits.ip() == null) {
            throw missing(name + ".ip");
        }
    }

    private static IllegalArgumentException missing(String key) {
        return new IllegalArgumentException("Missing setting app.rate-limit." + key);
    }
}

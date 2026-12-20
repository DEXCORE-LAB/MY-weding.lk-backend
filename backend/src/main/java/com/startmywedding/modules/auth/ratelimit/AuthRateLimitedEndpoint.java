package com.startmywedding.modules.auth.ratelimit;

import java.util.function.Function;

import com.startmywedding.modules.auth.config.RateLimitProperties;
import com.startmywedding.modules.auth.config.RateLimitProperties.EndpointLimits;

/**
 * The public auth endpoints that are rate limited (SMW-106), each with its own settings.
 * The path is only used in log lines.
 */
public enum AuthRateLimitedEndpoint {

    LOGIN("/api/v1/auth/login", RateLimitProperties::login),
    REGISTER_COUPLE("/api/v1/auth/register/couple", RateLimitProperties::registerCouple),
    REGISTER_VENDOR("/api/v1/auth/register/vendor", RateLimitProperties::registerVendor),
    VERIFY_EMAIL("/api/v1/auth/verify-email", RateLimitProperties::verifyEmail),
    RESEND_VERIFICATION("/api/v1/auth/resend-verification", RateLimitProperties::resendVerification),
    FORGOT_PASSWORD("/api/v1/auth/forgot-password", RateLimitProperties::forgotPassword),
    RESET_PASSWORD("/api/v1/auth/reset-password", RateLimitProperties::resetPassword);

    private final String path;
    private final Function<RateLimitProperties, EndpointLimits> settings;

    AuthRateLimitedEndpoint(String path, Function<RateLimitProperties, EndpointLimits> settings) {
        this.path = path;
        this.settings = settings;
    }

    public String path() {
        return path;
    }

    // This endpoint's ip/email limits from app.rate-limit.*
    public EndpointLimits limits(RateLimitProperties properties) {
        return settings.apply(properties);
    }
}

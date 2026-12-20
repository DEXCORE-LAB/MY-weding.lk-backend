package com.startmywedding.modules.auth.service;

// Machine-readable ErrorResponse.code values for auth errors; the frontend reacts on these, not on messages.
// The vendor login 403 codes live in VendorLoginBlock.
public final class AuthErrorCodes {

    // Wrong, expired or missing code, or unknown/disabled email: one code on purpose
    public static final String VERIFICATION_CODE_INVALID = "VERIFICATION_CODE_INVALID";
    public static final String VERIFICATION_CODE_LOCKED = "VERIFICATION_CODE_LOCKED";
    public static final String RESEND_COOLDOWN = "RESEND_COOLDOWN";
    public static final String VENDOR_REAPPLY_COOLDOWN = "VENDOR_REAPPLY_COOLDOWN";
    public static final String VENDOR_APPLICATION_UNDER_REVIEW = "VENDOR_APPLICATION_UNDER_REVIEW";
    // Login/refresh 403 for a couple who hasn't entered the email code yet (SMW-94)
    public static final String EMAIL_NOT_VERIFIED = "EMAIL_NOT_VERIFIED";
    // 429 from the per-IP / per-email rate limits (SMW-106); the same for both on purpose
    public static final String RATE_LIMIT_EXCEEDED = "RATE_LIMIT_EXCEEDED";

    private AuthErrorCodes() {
    }
}

package com.startmywedding.modules.vendor.service;

// Machine-readable ErrorResponse.code values for the vendor application endpoint (SMW-96)
public final class VendorApplicationErrorCodes {

    // Missing, wrong, expired or used token, or the account isn't waiting for an application
    public static final String APPLICATION_TOKEN_INVALID = "APPLICATION_TOKEN_INVALID";
    // Same text as the auth module's 401, so every token problem looks the same
    public static final String INVALID_TOKEN_MESSAGE = "Invalid or expired application token";

    // The vendor already has a profile that is PENDING, APPROVED or SUSPENDED
    public static final String VENDOR_APPLICATION_NOT_ALLOWED = "VENDOR_APPLICATION_NOT_ALLOWED";

    private VendorApplicationErrorCodes() {
    }
}

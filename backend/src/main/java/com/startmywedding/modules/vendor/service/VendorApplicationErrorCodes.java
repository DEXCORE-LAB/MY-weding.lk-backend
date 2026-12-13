package com.startmywedding.modules.vendor.service;

// Machine-readable ErrorResponse.code values for vendor applications (SMW-96) and their review (SMW-105)
public final class VendorApplicationErrorCodes {

    // Missing, wrong, expired or used token, or the account isn't waiting for an application
    public static final String APPLICATION_TOKEN_INVALID = "APPLICATION_TOKEN_INVALID";
    // Same text as the auth module's 401, so every token problem looks the same
    public static final String INVALID_TOKEN_MESSAGE = "Invalid or expired application token";

    // The vendor already has a profile that is PENDING, APPROVED or SUSPENDED
    public static final String VENDOR_APPLICATION_NOT_ALLOWED = "VENDOR_APPLICATION_NOT_ALLOWED";

    // Approved or rejected before, maybe by another admin a moment ago
    public static final String APPLICATION_ALREADY_REVIEWED = "APPLICATION_ALREADY_REVIEWED";
    public static final String ALREADY_REVIEWED_MESSAGE = "This application was already reviewed";

    // The application is pending but the vendor or the account isn't: bad data, nothing is changed
    public static final String VENDOR_STATUS_CONFLICT = "VENDOR_STATUS_CONFLICT";
    public static final String STATUS_CONFLICT_MESSAGE = "This vendor isn't waiting for a review";

    private VendorApplicationErrorCodes() {
    }
}

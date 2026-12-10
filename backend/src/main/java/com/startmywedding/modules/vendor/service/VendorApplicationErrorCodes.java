package com.startmywedding.modules.vendor.service;

// Machine-readable ErrorResponse.code values for the vendor application endpoint (SMW-96)
public final class VendorApplicationErrorCodes {

    // The vendor already has a profile that is PENDING, APPROVED or SUSPENDED
    public static final String VENDOR_APPLICATION_NOT_ALLOWED = "VENDOR_APPLICATION_NOT_ALLOWED";

    private VendorApplicationErrorCodes() {
    }
}

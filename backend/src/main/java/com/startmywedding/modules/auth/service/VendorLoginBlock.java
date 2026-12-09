package com.startmywedding.modules.auth.service;

import java.util.Optional;

import com.startmywedding.common.exception.ForbiddenException;
import com.startmywedding.modules.user.entity.VendorAccountStatus;

/**
 * Why a vendor can't log in yet (SMW-90). The code goes into ErrorResponse.code for the frontend.
 * Only used after the password was correct, so the status can't be probed.
 */
public enum VendorLoginBlock {

    VENDOR_REGISTRATION_INCOMPLETE(
            "Your vendor registration isn't finished. Register again with this email to continue."),
    VENDOR_PENDING_REVIEW("Your application is under review. We'll email you when it's decided."),
    VENDOR_REJECTED(
            "Your application was not approved. Check your email for the reasons, then register again to re-apply.");

    private final String message;

    VendorLoginBlock(String message) {
        this.message = message;
    }

    public String message() {
        return message;
    }

    public ForbiddenException toException() {
        return new ForbiddenException(message, name());
    }

    // Empty only for APPROVED. No status at all (hand-made row) counts as unfinished: fail closed.
    public static Optional<VendorLoginBlock> forStatus(VendorAccountStatus status) {
        if (status == null) {
            return Optional.of(VENDOR_REGISTRATION_INCOMPLETE);
        }
        return switch (status) {
            case APPROVED -> Optional.empty();
            case EMAIL_NOT_VERIFIED, APPLICATION_NOT_SUBMITTED -> Optional.of(VENDOR_REGISTRATION_INCOMPLETE);
            case PENDING_REVIEW -> Optional.of(VENDOR_PENDING_REVIEW);
            case REJECTED -> Optional.of(VENDOR_REJECTED);
        };
    }
}

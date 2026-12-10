package com.startmywedding.modules.user.entity;

import java.util.EnumSet;
import java.util.Set;

/**
 * Where a vendor account is in sign-up (SMW-90). Only APPROVED vendors can log in.
 * Couples and admins have no vendor status (null).
 * This enum is the one place that says which moves are allowed.
 */
public enum VendorAccountStatus {
    EMAIL_NOT_VERIFIED,
    APPLICATION_NOT_SUBMITTED,
    PENDING_REVIEW,
    APPROVED,
    REJECTED;

    /**
     * Allowed moves:
     * verify email, submit the application, admin decision, and re-apply (back to EMAIL_NOT_VERIFIED).
     * APPROVED is final here; blocking an approved vendor is done with UserStatus.DISABLED.
     */
    public Set<VendorAccountStatus> allowedNext() {
        return switch (this) {
            case EMAIL_NOT_VERIFIED -> EnumSet.of(APPLICATION_NOT_SUBMITTED, EMAIL_NOT_VERIFIED);
            case APPLICATION_NOT_SUBMITTED -> EnumSet.of(PENDING_REVIEW, EMAIL_NOT_VERIFIED);
            case PENDING_REVIEW -> EnumSet.of(APPROVED, REJECTED);
            case APPROVED -> EnumSet.noneOf(VendorAccountStatus.class);
            case REJECTED -> EnumSet.of(EMAIL_NOT_VERIFIED);
        };
    }

    public boolean canMoveTo(VendorAccountStatus next) {
        return next != null && allowedNext().contains(next);
    }
}

package com.startmywedding.modules.user.exception;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.modules.user.entity.VendorAccountStatus;

// 400: a vendor status move the rules don't allow, e.g. APPROVED -> PENDING_REVIEW.
public class InvalidVendorStatusTransitionException extends BadRequestException {

    public InvalidVendorStatusTransitionException(VendorAccountStatus from, VendorAccountStatus to) {
        super("Vendor account can't move from " + (from == null ? "no status" : from.name()) + " to " + to.name());
    }
}

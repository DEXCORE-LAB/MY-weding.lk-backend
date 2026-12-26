package com.startmywedding.modules.vendor.service;

/**
 * What the vendor module may ask about a vendor's couples (SMW-134). The booking module implements it,
 * so vendor never imports booking (booking already uses vendor).
 */
public interface VendorCouples {

    /**
     * True if the couple ever sent this vendor a booking request, in any status.
     */
    boolean hasRequested(Long vendorId, Long coupleUserId);
}

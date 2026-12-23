package com.startmywedding.modules.vendor.service;

import java.math.BigDecimal;

/**
 * What the booking module copies from a package when a couple sends a request (SMW-133).
 * Plain values only, never the entity. Same flags as PackageForTask, so the caller can refuse
 * deleted, unpublished or not-approved ones.
 */
public record PackageForBooking(
        Long id,
        Long vendorId,
        String vendorBusinessName,
        String vendorCategoryCode,
        String name,
        String description,
        BigDecimal price,
        int advancePercent,
        boolean published,
        boolean deleted,
        boolean vendorApproved) {
}

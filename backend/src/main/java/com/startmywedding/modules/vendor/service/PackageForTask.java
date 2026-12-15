package com.startmywedding.modules.vendor.service;

import java.math.BigDecimal;

/**
 * What other modules may know about a package. Plain values only, never the entity.
 * The caller decides what to do with deleted, unpublished or not-approved ones.
 */
public record PackageForTask(
        Long id,
        Long vendorId,
        String vendorBusinessName,
        String vendorCategoryCode,
        String name,
        BigDecimal price,
        boolean published,
        boolean deleted,
        boolean vendorApproved) {
}

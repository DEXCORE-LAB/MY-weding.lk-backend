package com.startmywedding.modules.vendor.repository;

import java.math.BigDecimal;

/**
 * One row of VendorPackageRepository.findLookupRow. Enum columns come back as plain strings.
 */
public interface PackageLookupRow {

    Long getId();

    Long getVendorId();

    String getVendorBusinessName();

    String getVendorCategoryCode();

    String getVendorStatus();

    String getName();

    BigDecimal getPrice();

    String getStatus();

    String getVisibility();

    Long getCustomForCoupleId();

    // 1 when deleted_at is set, else 0
    Number getDeleted();

    // For the booking copy (SMW-133)
    String getDescription();

    Number getAdvancePercent();
}

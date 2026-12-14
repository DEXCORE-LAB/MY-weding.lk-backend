package com.startmywedding.modules.vendor.dto.response;

import java.math.BigDecimal;
import java.util.List;

/**
 * A published package with its vendor, for compare and the couple's private list. price is the total in LKR.
 */
public record PackageWithVendorResponse(
        Long id,
        Long vendorId,
        String vendorBusinessName,
        String categoryCode,
        String name,
        String description,
        BigDecimal price,
        Integer advancePercent,
        boolean privatePackage,
        List<PackageAttributeResponse> attributes) {
}

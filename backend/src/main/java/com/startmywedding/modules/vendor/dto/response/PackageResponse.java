package com.startmywedding.modules.vendor.dto.response;

import java.math.BigDecimal;
import java.util.List;

/**
 * A public, published package on the vendor page. price is the total in LKR.
 */
public record PackageResponse(
        Long id,
        String name,
        String description,
        BigDecimal price,
        Integer advancePercent,
        List<PackageAttributeResponse> attributes) {
}

package com.startmywedding.modules.vendor.dto.response;

import java.math.BigDecimal;

import com.startmywedding.modules.vendor.entity.District;

/**
 * A vendor card in the public directory.
 * coverImageUrl and averageRating stay null until portfolio (Sprint 2) and reviews (forum) exist.
 */
public record VendorSummaryResponse(
        Long id,
        String businessName,
        CategorySummary category,
        District district,
        String shortDescription,
        BigDecimal startingPrice,
        String coverImageUrl,
        Double averageRating,
        int reviewCount) {
}

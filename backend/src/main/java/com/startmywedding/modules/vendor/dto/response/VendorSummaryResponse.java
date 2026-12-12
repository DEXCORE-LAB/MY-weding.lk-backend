package com.startmywedding.modules.vendor.dto.response;

import java.math.BigDecimal;

import com.startmywedding.modules.vendor.entity.District;

/**
 * A vendor card in the public directory.
 * coverImageUrl and averageRating stay null until portfolio (Sprint 2) and reviews (forum) exist.
 * verifiedDocument is true only for an APPROVED vendor that sent a PDF proof (SMW-98 badge).
 * Rating and review count are never made up: null / 0 means "no data", the frontend hides them.
 */
public record VendorSummaryResponse(
        Long id,
        String businessName,
        CategorySummary category,
        District district,
        String shortDescription,
        BigDecimal startingPrice,
        String coverImageUrl,
        boolean verifiedDocument,
        Double averageRating,
        int reviewCount) {
}

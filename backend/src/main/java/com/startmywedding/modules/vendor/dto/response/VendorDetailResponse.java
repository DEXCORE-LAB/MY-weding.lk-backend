package com.startmywedding.modules.vendor.dto.response;

import java.math.BigDecimal;
import java.util.List;

import com.startmywedding.modules.vendor.entity.District;

/**
 * The public vendor page. averageRating stays null and reviewCount 0 until reviews exist.
 * verifiedDocument is true only for an APPROVED vendor that sent a PDF proof (SMW-98 badge).
 * Rating and review count are never made up: null / 0 means "no data", the frontend hides them.
 */
public record VendorDetailResponse(
        Long id,
        String businessName,
        CategorySummary category,
        District district,
        String description,
        String address,
        BigDecimal latitude,
        BigDecimal longitude,
        String phone,
        String email,
        String websiteUrl,
        String facebookUrl,
        String instagramUrl,
        BigDecimal startingPrice,
        boolean verifiedDocument,
        Double averageRating,
        int reviewCount,
        List<PackageResponse> packages) {
}

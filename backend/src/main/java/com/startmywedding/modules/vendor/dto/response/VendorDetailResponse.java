package com.startmywedding.modules.vendor.dto.response;

import java.math.BigDecimal;
import java.util.List;

import com.startmywedding.modules.vendor.entity.District;

/**
 * The public vendor page. averageRating stays null and reviewCount 0 until reviews exist.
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
        Double averageRating,
        int reviewCount,
        List<PackageResponse> packages) {
}

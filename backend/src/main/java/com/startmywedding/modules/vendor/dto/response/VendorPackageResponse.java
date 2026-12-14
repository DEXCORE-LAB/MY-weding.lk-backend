package com.startmywedding.modules.vendor.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.startmywedding.modules.vendor.entity.PackageStatus;
import com.startmywedding.modules.vendor.entity.PackageVisibility;

/**
 * A package as its own vendor sees it. editsLeftThisMonth is null when edits aren't counted
 * (private or draft packages). coupleUserId is only set for private ones.
 */
public record VendorPackageResponse(
        Long id,
        String name,
        String description,
        BigDecimal price,
        Integer advancePercent,
        PackageVisibility visibility,
        Long coupleUserId,
        PackageStatus status,
        boolean locked,
        int displayOrder,
        Integer editsLeftThisMonth,
        List<PackageAttributeResponse> attributes,
        Instant createdAt,
        Instant updatedAt) {
}

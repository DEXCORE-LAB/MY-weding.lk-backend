package com.startmywedding.modules.vendor.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.startmywedding.modules.user.dto.CoupleNames;
import com.startmywedding.modules.vendor.entity.PackageStatus;
import com.startmywedding.modules.vendor.entity.PackageVisibility;

/**
 * A package as its own vendor sees it. editsLeftThisMonth is null when edits aren't counted
 * (private or draft packages). coupleUserId and coupleNames are only set for private ones; coupleNames is
 * null if the couple's account is gone, and its names are null for old accounts (SMW-134).
 */
public record VendorPackageResponse(
        Long id,
        String name,
        String description,
        BigDecimal price,
        Integer advancePercent,
        PackageVisibility visibility,
        Long coupleUserId,
        CoupleNames coupleNames,
        PackageStatus status,
        boolean locked,
        int displayOrder,
        Integer editsLeftThisMonth,
        List<PackageAttributeResponse> attributes,
        Instant createdAt,
        Instant updatedAt) {
}

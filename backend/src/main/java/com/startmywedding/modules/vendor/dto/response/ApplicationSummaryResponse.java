package com.startmywedding.modules.vendor.dto.response;

import java.time.Instant;

import com.startmywedding.modules.vendor.entity.District;
import com.startmywedding.modules.vendor.entity.VendorApplicationStatus;

/**
 * One row of the admin application list (SMW-105). Business details are the vendor's current ones.
 * hasProof only says a PDF exists; the storage key is never sent.
 */
public record ApplicationSummaryResponse(
        Long id,
        String businessName,
        CategorySummary category,
        District district,
        String email,
        Instant submittedAt,
        boolean hasProof,
        String socialLink,
        VendorApplicationStatus status) {
}

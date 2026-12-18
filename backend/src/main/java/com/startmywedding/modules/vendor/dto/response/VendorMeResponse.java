package com.startmywedding.modules.vendor.dto.response;

import com.startmywedding.modules.vendor.entity.District;

/**
 * The logged-in vendor's own short profile (SMW-110), e.g. for the package form.
 * category is returned even if an admin has made it inactive since.
 */
public record VendorMeResponse(
        Long id,
        String businessName,
        District district,
        CategorySummary category) {
}

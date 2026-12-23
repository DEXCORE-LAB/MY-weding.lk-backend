package com.startmywedding.modules.vendor.dto.response;

import com.startmywedding.modules.vendor.entity.District;

/**
 * The logged-in vendor's own profile: SMW-110 (package form) + SMW-121 (business profile page).
 * category is returned even if an admin has made it inactive since. email is the login email.
 * verifiedDocument follows the public badge rule (APPROVED + PDF proof).
 */
public record VendorMeResponse(
        Long id,
        String businessName,
        District district,
        CategorySummary category,
        String description,
        String phone,
        String email,
        String address,
        String websiteUrl,
        String facebookUrl,
        String instagramUrl,
        boolean verifiedDocument) {
}

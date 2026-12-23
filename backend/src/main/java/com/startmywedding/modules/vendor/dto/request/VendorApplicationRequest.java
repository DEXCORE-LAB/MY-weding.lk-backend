package com.startmywedding.modules.vendor.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * The "data" part of POST /api/v1/vendor-applications (SMW-96).
 * Category, district and proof are checked by ValidApplicationValidator; the service runs all checks
 * after the token check, so there is no @Valid on the controller.
 */
public record VendorApplicationRequest(
        @NotBlank @Size(max = 120)
        String businessName,

        // Shared with the business profile (VendorFieldRules)
        @NotBlank
        @Pattern(regexp = VendorFieldRules.PHONE_REGEX, message = VendorFieldRules.PHONE_MESSAGE)
        String phone,

        // Category code from GET /api/v1/categories, e.g. PHOTOGRAPHER
        @NotBlank
        String category,

        // District code, e.g. COLOMBO
        @NotBlank
        String district,

        @Size(max = VendorFieldRules.DESCRIPTION_MAX)
        String description,

        // Optional; blank means no link
        @Size(max = 500)
        @Pattern(regexp = VendorFieldRules.HTTPS_LINK_REGEX, message = VendorFieldRules.HTTPS_LINK_MESSAGE)
        String socialLink) {
}

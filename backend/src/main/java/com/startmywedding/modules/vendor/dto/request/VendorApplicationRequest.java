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

        // Same rule as the couple register phone (RegisterRequest), but required here
        @NotBlank
        @Pattern(regexp = "^\\+?[0-9]{9,15}$", message = "must be 9 to 15 digits, optionally starting with +")
        String phone,

        // Category code from GET /api/v1/categories, e.g. PHOTOGRAPHER
        @NotBlank
        String category,

        // District code, e.g. COLOMBO
        @NotBlank
        String district,

        @Size(max = 2000)
        String description,

        // Optional; blank means no link
        @Size(max = 500)
        @Pattern(regexp = "^(\\s*|https://\\S+)$", message = "must be a link starting with https://")
        String socialLink) {
}

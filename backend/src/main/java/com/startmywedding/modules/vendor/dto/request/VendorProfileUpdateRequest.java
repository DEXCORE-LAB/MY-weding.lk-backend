package com.startmywedding.modules.vendor.dto.request;

import com.startmywedding.modules.vendor.entity.District;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Body of PUT /api/v1/vendor/me (SMW-121). Replaces all 7 fields; blank optional fields are cleared.
 * Business name, category, email and the badge are not here, so sending them changes nothing.
 * The service validates after the approval check, so there is no @Valid on the controller.
 */
public record VendorProfileUpdateRequest(
        @Size(max = VendorFieldRules.DESCRIPTION_MAX)
        String description,

        @NotBlank
        @Pattern(regexp = VendorFieldRules.PHONE_REGEX, message = VendorFieldRules.PHONE_MESSAGE)
        String phone,

        // An unknown code fails JSON reading (400 "Malformed request body"), like package visibility
        @NotNull
        District district,

        @Size(max = 255)
        String address,

        @Size(max = 255)
        @Pattern(regexp = VendorFieldRules.HTTPS_LINK_REGEX, message = VendorFieldRules.HTTPS_LINK_MESSAGE)
        String websiteUrl,

        @Size(max = 255)
        @Pattern(regexp = VendorFieldRules.HTTPS_LINK_REGEX, message = VendorFieldRules.HTTPS_LINK_MESSAGE)
        String facebookUrl,

        @Size(max = 255)
        @Pattern(regexp = VendorFieldRules.HTTPS_LINK_REGEX, message = VendorFieldRules.HTTPS_LINK_MESSAGE)
        String instagramUrl) {
}

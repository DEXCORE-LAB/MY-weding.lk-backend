package com.startmywedding.modules.guest.dto.request;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.startmywedding.modules.guest.entity.GuestSide;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Body of POST and PUT /api/v1/couple/households. PUT replaces everything:
 * contact details or notes left out are cleared.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record HouseholdRequest(
        @Schema(description = "Trimmed before saving", example = "Perera family")
        @NotBlank @Size(max = 100) String name,

        @Schema(description = "BRIDE, GROOM or BOTH")
        @NotNull GuestSide side,

        @Schema(description = "Where the invitation goes; blank is saved as none", example = "perera@example.com")
        @Email @Size(max = 255) String contactEmail,

        @Schema(description = "Digits with an optional leading +; blank is saved as none", example = "+94771234567")
        @Pattern(regexp = "^$|^\\+?[0-9]{9,15}$", message = "must be 9 to 15 digits, optionally starting with +")
        String contactPhone,

        @Schema(description = "The couple's own notes; blank is saved as none")
        @Size(max = 500) String notes) {
}

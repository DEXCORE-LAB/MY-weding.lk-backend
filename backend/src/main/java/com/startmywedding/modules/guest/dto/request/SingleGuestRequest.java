package com.startmywedding.modules.guest.dto.request;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.startmywedding.modules.guest.entity.GuestSide;
import com.startmywedding.modules.guest.entity.RsvpStatus;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Body of POST and PUT /api/v1/couple/single-guests. PUT replaces everything:
 * contact details, notes or tableLabel left out are cleared.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SingleGuestRequest(

        @Schema(description = "FRIEND or OTHER")
        @NotNull SingleGuestType type,

        @Schema(description = "Trimmed before saving", example = "Nimal Perera")
        @NotBlank @Size(max = 100) String fullName,

        @Schema(description = "BRIDE, GROOM or BOTH")
        @NotNull GuestSide side,

        @Schema(description = "Where the invitation goes; blank is saved as none", example = "nimal@example.com")
        @Email @Size(max = 255) String email,

        @Schema(description = "Digits with an optional leading +; blank is saved as none", example = "+94771234567")
        @Pattern(regexp = "^$|^\\+?[0-9]{9,15}$", message = "must be 9 to 15 digits, optionally starting with +")
        String phone,

        @Schema(description = "The couple's own notes; blank is saved as none")
        @Size(max = 500) String notes,

        @Schema(description = "Always sent, so a PUT never resets an answer by accident. PENDING for a new guest")
        @NotNull RsvpStatus rsvpStatus,

        @Schema(description = "Only for ACCEPTED guests; blank is saved as none", example = "Table 7")
        @Size(max = 30) String tableLabel) {
}

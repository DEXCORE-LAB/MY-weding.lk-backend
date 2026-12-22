package com.startmywedding.modules.task.dto.request;

import java.time.LocalDate;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

// Body of PUT /api/v1/couple/wedding. Replaces all three fields; null clears one.
@JsonIgnoreProperties(ignoreUnknown = true)
public record WeddingDetailsRequest(
        @Schema(description = "Wedding day (yyyy-MM-dd). Can't be before today in Sri Lanka, unless it's the date "
                + "already saved. Null clears it.", example = "2027-03-14", nullable = true)
        LocalDate weddingDate,

        @Schema(description = "Venue name, up to 100 characters. Trimmed; blank clears it.",
                example = "Cinnamon Grand", nullable = true)
        @Size(max = 100) String venueName,

        // String, not the enum, so an unknown code is a field error instead of "Malformed request body"
        @Schema(description = "District code, same codes as vendors (e.g. COLOMBO). Null clears it.",
                example = "COLOMBO", nullable = true)
        String district) {
}

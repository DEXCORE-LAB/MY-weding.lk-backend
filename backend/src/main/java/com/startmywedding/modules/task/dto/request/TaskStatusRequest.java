package com.startmywedding.modules.task.dto.request;

import java.math.BigDecimal;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.startmywedding.modules.task.entity.TaskStatus;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Body of PATCH /api/v1/couple/tasks/{id}/status. The external fields are only for EXTERNAL_VENDOR.
 * Any other JSON field is ignored.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TaskStatusRequest(
        @Schema(description = "NO_VENDOR, EXTERNAL_VENDOR or COMPLETED; the others belong to the booking flow")
        @NotNull TaskStatus status,

        @Schema(description = "Required for EXTERNAL_VENDOR, trimmed", example = "Nimal Flowers")
        @Size(max = 120) String externalVendorName,

        @Schema(description = "Phone or email, only for EXTERNAL_VENDOR", example = "0771234567")
        @Size(max = 120) String externalVendorContact,

        @Schema(description = "Agreed price in LKR, only for EXTERNAL_VENDOR", example = "40000.00")
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal externalPrice) {

    public boolean hasExternalFields() {
        return externalVendorName != null || externalVendorContact != null || externalPrice != null;
    }
}

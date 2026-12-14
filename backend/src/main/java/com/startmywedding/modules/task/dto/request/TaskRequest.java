package com.startmywedding.modules.task.dto.request;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Body of POST and PUT /api/v1/couple/tasks. Only the fields the couple may edit:
 * status, package, price and the external vendor change through their own actions.
 * Any other JSON field (e.g. "status") is ignored, never mapped.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TaskRequest(
        @Schema(description = "Trimmed before saving", example = "Book a henna artist")
        @NotBlank @Size(max = 120) String title,

        @Schema(description = "Id from GET /api/v1/categories; leave out for a task without a vendor")
        Long vendorCategoryId,

        @Schema(description = "Id of one of the couple's budget categories; leave out for uncategorised")
        Long budgetCategoryId,

        @Schema(description = "The couple's own guess in LKR, planning only", example = "25000.00")
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal estimatedCost,

        LocalDate dueDate,

        @Schema(description = "Leave out on create to put the task at the end; on update to keep its place")
        @Min(0) @Max(10000) Integer displayOrder) {
}

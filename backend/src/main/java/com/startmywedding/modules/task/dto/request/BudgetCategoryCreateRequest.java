package com.startmywedding.modules.task.dto.request;

import java.math.BigDecimal;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// Body of POST /api/v1/couple/budget/categories
@JsonIgnoreProperties(ignoreUnknown = true)
public record BudgetCategoryCreateRequest(
        @Schema(description = "Trimmed before saving; unique per couple, ignoring case", example = "Henna")
        @NotBlank @Size(max = 60) String name,

        @Schema(description = "Planned amount in LKR; 0 when left out", example = "30000.00")
        @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal plannedAmount,

        @Schema(description = "Leave out to put the category at the end")
        @Min(0) @Max(10000) Integer displayOrder) {
}

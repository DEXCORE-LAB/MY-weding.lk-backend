package com.startmywedding.modules.task.dto.request;

import java.math.BigDecimal;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// Body of PUT /api/v1/couple/budget/categories/{id}. Unlike create, plannedAmount is required.
@JsonIgnoreProperties(ignoreUnknown = true)
public record BudgetCategoryUpdateRequest(
        @Schema(description = "Trimmed before saving; unique per couple, ignoring case", example = "Henna & mehendi")
        @NotBlank @Size(max = 60) String name,

        @Schema(description = "Planned amount in LKR", example = "35000.00")
        @NotNull @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal plannedAmount,

        @Schema(description = "Leave out to keep its place")
        @Min(0) @Max(10000) Integer displayOrder) {
}

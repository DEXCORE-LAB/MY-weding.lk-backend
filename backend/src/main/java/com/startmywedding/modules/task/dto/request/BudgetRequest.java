package com.startmywedding.modules.task.dto.request;

import java.math.BigDecimal;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

// Body of PUT /api/v1/couple/budget. Once set, the total can't go back to "not set".
@JsonIgnoreProperties(ignoreUnknown = true)
public record BudgetRequest(
        @Schema(description = "The couple's total budget in LKR, 0 or more", example = "2500000.00")
        @NotNull @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal totalBudget) {
}

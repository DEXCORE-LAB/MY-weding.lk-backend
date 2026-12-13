package com.startmywedding.modules.task.dto.response;

import java.math.BigDecimal;

import io.swagger.v3.oas.annotations.media.Schema;

// Just the total; spent and remaining come with the budget summary.
public record BudgetResponse(
        @Schema(description = "In LKR; null while the couple hasn't set it") BigDecimal totalBudget) {
}

package com.startmywedding.modules.task.dto.response;

import java.math.BigDecimal;

// Spent per category comes with the budget summary (LP: no hasExpenses here).
public record BudgetCategoryResponse(
        Long id,
        String name,
        BigDecimal plannedAmount,
        int displayOrder) {
}

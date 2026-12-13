package com.startmywedding.modules.task.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;

// Category id only: the frontend already has the category names.
public record ExpenseResponse(
        Long id,
        Long budgetCategoryId,
        String title,
        BigDecimal amount,
        LocalDate paidOn,
        String note) {
}

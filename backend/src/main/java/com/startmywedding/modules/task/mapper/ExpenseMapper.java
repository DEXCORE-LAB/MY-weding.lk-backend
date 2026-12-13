package com.startmywedding.modules.task.mapper;

import com.startmywedding.modules.task.dto.response.ExpenseResponse;
import com.startmywedding.modules.task.entity.Expense;

public final class ExpenseMapper {

    private ExpenseMapper() {
    }

    public static ExpenseResponse toResponse(Expense expense) {
        return new ExpenseResponse(
                expense.getId(),
                expense.getBudgetCategoryId(),
                expense.getTitle(),
                expense.getAmount(),
                expense.getPaidOn(),
                expense.getNote());
    }
}

package com.startmywedding.modules.task.mapper;

import com.startmywedding.modules.task.dto.response.BudgetCategoryResponse;
import com.startmywedding.modules.task.dto.response.BudgetResponse;
import com.startmywedding.modules.task.entity.BudgetCategory;
import com.startmywedding.modules.task.entity.CoupleBudget;

public final class BudgetMapper {

    private BudgetMapper() {
    }

    // No row yet means "not set"
    public static BudgetResponse toResponse(CoupleBudget budget) {
        return new BudgetResponse(budget == null ? null : budget.getTotalBudget());
    }

    public static BudgetCategoryResponse toResponse(BudgetCategory category) {
        return new BudgetCategoryResponse(
                category.getId(),
                category.getName(),
                category.getPlannedAmount(),
                category.getDisplayOrder());
    }
}

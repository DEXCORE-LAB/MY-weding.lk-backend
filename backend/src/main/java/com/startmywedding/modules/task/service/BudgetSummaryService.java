package com.startmywedding.modules.task.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.modules.task.dto.response.BudgetSummaryResponse;
import com.startmywedding.modules.task.dto.response.BudgetSummaryResponse.CategorySummary;
import com.startmywedding.modules.task.entity.BudgetCategory;
import com.startmywedding.modules.task.entity.CoupleBudget;
import com.startmywedding.modules.task.repository.BudgetCategoryRepository;
import com.startmywedding.modules.task.repository.CategoryAmount;
import com.startmywedding.modules.task.repository.CoupleBudgetRepository;
import com.startmywedding.modules.task.repository.ExpenseRepository;
import com.startmywedding.modules.task.repository.TaskRepository;

/**
 * The budget summary (SMW-107, LP's formula in task-model.md section 4). Calculated on every call.
 * The controller calls PlanningSetupService.ensureDefaults before this.
 */
@Service
public class BudgetSummaryService {

    private final CoupleBudgetRepository budgetRepository;
    private final BudgetCategoryRepository categoryRepository;
    private final ExpenseRepository expenseRepository;
    private final TaskRepository taskRepository;

    public BudgetSummaryService(CoupleBudgetRepository budgetRepository, BudgetCategoryRepository categoryRepository,
            ExpenseRepository expenseRepository, TaskRepository taskRepository) {
        this.budgetRepository = budgetRepository;
        this.categoryRepository = categoryRepository;
        this.expenseRepository = expenseRepository;
        this.taskRepository = taskRepository;
    }

    // One read-only transaction: every query sees the same snapshot
    @Transactional(readOnly = true)
    public BudgetSummaryResponse summary(Long coupleUserId) {
        BigDecimal total = budgetRepository.findByCoupleUserId(coupleUserId)
                .map(CoupleBudget::getTotalBudget)
                .orElse(null);
        List<BudgetCategory> categories = categoryRepository.findByCoupleUserIdOrderByDisplayOrderAscIdAsc(coupleUserId);

        // Grouped sums; a null key is "no category" (only tasks can have that)
        Map<Long, BigDecimal> spentBy = byCategory(expenseRepository.sumAmountsByCategory(coupleUserId));
        Map<Long, BigDecimal> packagesBy = byCategory(taskRepository.sumSelectedPricesByCategory(coupleUserId));
        Map<Long, BigDecimal> externalBy = byCategory(taskRepository.sumExternalPricesByCategory(coupleUserId));

        BigDecimal spent = sum(spentBy);
        BigDecimal packages = sum(packagesBy);
        BigDecimal external = sum(externalBy);
        BigDecimal commitments = packages.add(external);
        BigDecimal planned = money(categories.stream()
                .map(BudgetCategory::getPlannedAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add));

        BigDecimal remaining = total == null ? null : money(total.subtract(spent).subtract(commitments));
        BigDecimal unallocated = total == null ? null : money(total.subtract(planned));

        List<CategorySummary> perCategory = categories.stream()
                .map(category -> categorySummary(category, spentBy, packagesBy, externalBy))
                .toList();

        return new BudgetSummaryResponse(
                total == null ? null : money(total),
                spent,
                packages,
                external,
                commitments,
                remaining,
                planned,
                unallocated,
                isNegative(remaining),
                isNegative(unallocated),
                money(get(packagesBy, null).add(get(externalBy, null))),
                perCategory);
    }

    private static CategorySummary categorySummary(BudgetCategory category, Map<Long, BigDecimal> spentBy,
            Map<Long, BigDecimal> packagesBy, Map<Long, BigDecimal> externalBy) {
        Long id = category.getId();
        BigDecimal planned = money(category.getPlannedAmount());
        BigDecimal spent = money(get(spentBy, id));
        BigDecimal committed = money(get(packagesBy, id).add(get(externalBy, id)));
        return new CategorySummary(id, category.getName(), planned, spent, committed,
                money(planned.subtract(spent).subtract(committed)));
    }

    // HashMap, because the "no category" key is null
    private static Map<Long, BigDecimal> byCategory(List<CategoryAmount> rows) {
        Map<Long, BigDecimal> amounts = new HashMap<>();
        for (CategoryAmount row : rows) {
            amounts.put(row.getBudgetCategoryId(), row.getTotal() == null ? BigDecimal.ZERO : row.getTotal());
        }
        return amounts;
    }

    private static BigDecimal get(Map<Long, BigDecimal> amounts, Long categoryId) {
        return amounts.getOrDefault(categoryId, BigDecimal.ZERO);
    }

    private static BigDecimal sum(Map<Long, BigDecimal> amounts) {
        return money(amounts.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    // Always 2 decimals, so an empty sum is 0.00 in the JSON
    private static BigDecimal money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }

    // No total means nothing to be over
    private static boolean isNegative(BigDecimal amount) {
        return amount != null && amount.signum() < 0;
    }
}

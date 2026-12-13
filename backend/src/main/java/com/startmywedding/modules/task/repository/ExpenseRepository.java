package com.startmywedding.modules.task.repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.startmywedding.modules.task.entity.Expense;

/**
 * Only the task module uses this. Every lookup is scoped to one couple.
 */
public interface ExpenseRepository extends JpaRepository<Expense, Long> {

    // Empty for another couple's expense, so the API answers 404.
    Optional<Expense> findByIdAndCoupleUserId(Long id, Long coupleUserId);

    // Sort comes from the Pageable.
    Page<Expense> findByCoupleUserId(Long coupleUserId, Pageable pageable);

    Page<Expense> findByCoupleUserIdAndBudgetCategoryId(Long coupleUserId, Long budgetCategoryId, Pageable pageable);

    // A category with expenses can't be deleted.
    boolean existsByBudgetCategoryId(Long budgetCategoryId);

    // Spent = all the couple's expenses.
    @Query("""
            select coalesce(sum(e.amount), 0) from Expense e
            where e.coupleUserId = :coupleUserId
            """)
    BigDecimal sumAmounts(@Param("coupleUserId") Long coupleUserId);

    @Query("""
            select e.budgetCategoryId as budgetCategoryId, sum(e.amount) as total from Expense e
            where e.coupleUserId = :coupleUserId
            group by e.budgetCategoryId
            """)
    List<CategoryAmount> sumAmountsByCategory(@Param("coupleUserId") Long coupleUserId);
}

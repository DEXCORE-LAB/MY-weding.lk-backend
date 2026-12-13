package com.startmywedding.modules.task.repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.startmywedding.modules.task.entity.BudgetCategory;

/**
 * Only the task module uses this. Every lookup is scoped to one couple.
 */
public interface BudgetCategoryRepository extends JpaRepository<BudgetCategory, Long> {

    // Id breaks ties, since two categories can share a display order.
    List<BudgetCategory> findByCoupleUserIdOrderByDisplayOrderAscIdAsc(Long coupleUserId);

    // Empty for another couple's category, so the API answers 404.
    Optional<BudgetCategory> findByIdAndCoupleUserId(Long id, Long coupleUserId);

    // Name checks ignore case. The service trims the name first.
    boolean existsByCoupleUserIdAndNameIgnoreCase(Long coupleUserId, String name);

    // Same, but skips the category being renamed.
    boolean existsByCoupleUserIdAndNameIgnoreCaseAndIdNot(Long coupleUserId, String name, Long id);

    @Query("""
            select coalesce(sum(c.plannedAmount), 0) from BudgetCategory c
            where c.coupleUserId = :coupleUserId
            """)
    BigDecimal sumPlannedAmounts(@Param("coupleUserId") Long coupleUserId);
}

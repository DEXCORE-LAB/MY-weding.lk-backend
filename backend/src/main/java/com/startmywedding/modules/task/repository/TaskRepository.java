package com.startmywedding.modules.task.repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.startmywedding.modules.task.entity.Task;
import com.startmywedding.modules.task.entity.TaskStatus;

/**
 * Only the task module uses this. Other modules go through the task service.
 */
public interface TaskRepository extends JpaRepository<Task, Long> {

    // Id breaks ties, since two tasks can share a display order.
    List<Task> findByCoupleUserIdOrderByDisplayOrderAscIdAsc(Long coupleUserId);

    // Same order, one status only.
    List<Task> findByCoupleUserIdAndStatusOrderByDisplayOrderAscIdAsc(Long coupleUserId, TaskStatus status);

    // 0 when the couple has no tasks, so a new task without an order goes to the end.
    @Query("select coalesce(max(t.displayOrder), 0) from Task t where t.coupleUserId = :coupleUserId")
    int findMaxDisplayOrder(@Param("coupleUserId") Long coupleUserId);

    // Marketplace prices count for every task with a package, except CANCELLED ones.
    @Query("""
            select coalesce(sum(t.selectedPrice), 0) from Task t
            where t.coupleUserId = :coupleUserId
              and t.selectedVendorPackageId is not null
              and t.status <> com.startmywedding.modules.task.entity.TaskStatus.CANCELLED
            """)
    BigDecimal sumSelectedPrices(@Param("coupleUserId") Long coupleUserId);

    // External prices count for every task with an external vendor (EXTERNAL_VENDOR or COMPLETED).
    @Query("""
            select coalesce(sum(t.externalPrice), 0) from Task t
            where t.coupleUserId = :coupleUserId
              and t.externalVendorName is not null
            """)
    BigDecimal sumExternalPrices(@Param("coupleUserId") Long coupleUserId);

    // Empty for another couple's task, so the API answers 404.
    Optional<Task> findByIdAndCoupleUserId(Long id, Long coupleUserId);

    // Same rule as sumSelectedPrices, per budget category. A null id is the uncategorised tasks.
    @Query("""
            select t.budgetCategoryId as budgetCategoryId, sum(t.selectedPrice) as total from Task t
            where t.coupleUserId = :coupleUserId
              and t.selectedVendorPackageId is not null
              and t.status <> com.startmywedding.modules.task.entity.TaskStatus.CANCELLED
            group by t.budgetCategoryId
            """)
    List<CategoryAmount> sumSelectedPricesByCategory(@Param("coupleUserId") Long coupleUserId);

    // Same rule as sumExternalPrices, per budget category.
    @Query("""
            select t.budgetCategoryId as budgetCategoryId, sum(t.externalPrice) as total from Task t
            where t.coupleUserId = :coupleUserId
              and t.externalVendorName is not null
            group by t.budgetCategoryId
            """)
    List<CategoryAmount> sumExternalPricesByCategory(@Param("coupleUserId") Long coupleUserId);
}

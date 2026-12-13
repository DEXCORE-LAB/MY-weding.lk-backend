package com.startmywedding.modules.task.entity;

import java.math.BigDecimal;

import com.startmywedding.common.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

/**
 * One budget category of a couple. Table created by V202612131635__task_create_budget_category_tables.sql.
 * Names are unique per couple, ignoring case (the column's collation).
 */
@Getter
@Setter
@Entity
@Table(name = "budget_category",
        uniqueConstraints = @UniqueConstraint(name = "uk_budget_category_couple_name",
                columnNames = { "couple_user_id", "name" }))
public class BudgetCategory extends BaseEntity {

    // Plain id, not a User link: modules don't share entities. The FK is in the database.
    @Column(name = "couple_user_id", nullable = false, updatable = false)
    private Long coupleUserId;

    @Column(name = "name", nullable = false, length = 60)
    private String name;

    // In LKR. The sum may be more than the total budget.
    @Column(name = "planned_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal plannedAmount = BigDecimal.ZERO;

    @Column(name = "display_order", nullable = false)
    private int displayOrder = 0;
}

package com.startmywedding.modules.task.entity;

import com.startmywedding.common.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

/**
 * A default budget category, copied into a couple's categories.
 * Table created by V202612131635__task_create_budget_category_tables.sql.
 */
@Getter
@Setter
@Entity
@Table(name = "budget_category_template",
        uniqueConstraints = @UniqueConstraint(name = "uk_budget_category_template_code", columnNames = "code"))
public class BudgetCategoryTemplate extends BaseEntity {

    // Stable key, task templates point to it.
    @Column(name = "code", nullable = false, length = 40)
    private String code;

    @Column(name = "name", nullable = false, length = 60)
    private String name;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;
}

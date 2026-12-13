package com.startmywedding.modules.task.entity;

import com.startmywedding.common.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * A default task, copied into a couple's tasks. Table created by V202611271547__task_create_and_seed_task_template.sql.
 */
@Getter
@Setter
@Entity
@Table(name = "task_template", indexes = {
        @Index(name = "idx_task_template_category", columnList = "vendor_category_id"),
        @Index(name = "idx_task_template_budget_category", columnList = "budget_category_code")
})
public class TaskTemplate extends BaseEntity {

    @Column(name = "title", nullable = false, length = 120)
    private String title;

    // Plain id, not a VendorCategory link: modules don't share entities. Null = no vendor needed.
    @Column(name = "vendor_category_id")
    private Long vendorCategoryId;

    // Code of a budget_category_template row. Null = no cost (e.g. the guest list).
    @Column(name = "budget_category_code", length = 40)
    private String budgetCategoryCode;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;
}

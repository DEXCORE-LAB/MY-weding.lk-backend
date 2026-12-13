package com.startmywedding.modules.task.entity;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.startmywedding.common.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * Money a couple spent on something that isn't on a vendor task.
 * Table created by V202612131637__task_create_expense_table.sql.
 */
@Getter
@Setter
@Entity
@Table(name = "expense", indexes = {
        @Index(name = "idx_expense_couple_paid", columnList = "couple_user_id, paid_on"),
        @Index(name = "idx_expense_category", columnList = "budget_category_id")
})
public class Expense extends BaseEntity {

    // Plain id, not a User link: modules don't share entities. The FK is in the database.
    @Column(name = "couple_user_id", nullable = false, updatable = false)
    private Long coupleUserId;

    // The couple's own budget category.
    @Column(name = "budget_category_id", nullable = false)
    private Long budgetCategoryId;

    @Column(name = "title", nullable = false, length = 120)
    private String title;

    // In LKR, more than 0.
    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "paid_on")
    private LocalDate paidOn;

    // Free text from the couple, never logged.
    @Column(name = "note", length = 500)
    private String note;
}

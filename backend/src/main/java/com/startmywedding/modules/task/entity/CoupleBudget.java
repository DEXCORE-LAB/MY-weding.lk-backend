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
 * A couple's total budget, one per couple. Table created by V202611271556__task_create_task_and_couple_budget_tables.sql.
 * Remaining budget is calculated, not stored.
 */
@Getter
@Setter
@Entity
@Table(name = "couple_budget",
        uniqueConstraints = @UniqueConstraint(name = "uk_couple_budget_couple", columnNames = "couple_user_id"))
public class CoupleBudget extends BaseEntity {

    // Plain id, not a User link: modules don't share entities. The FK is in the database.
    @Column(name = "couple_user_id", nullable = false, updatable = false)
    private Long coupleUserId;

    // In LKR.
    @Column(name = "total_budget", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalBudget;
}

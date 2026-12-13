package com.startmywedding.modules.task.entity;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.startmywedding.common.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * One planning task of a couple. Table created by V202611271556__task_create_task_and_couple_budget_tables.sql.
 * The database only allows the external vendor fields on EXTERNAL_VENDOR and COMPLETED tasks.
 */
@Getter
@Setter
@Entity
@Table(name = "task", indexes = {
        @Index(name = "idx_task_couple_order", columnList = "couple_user_id, display_order"),
        @Index(name = "idx_task_category", columnList = "vendor_category_id"),
        @Index(name = "idx_task_package", columnList = "selected_vendor_package_id"),
        @Index(name = "idx_task_budget_category", columnList = "budget_category_id")
})
public class Task extends BaseEntity {

    // Plain id, not a User link: modules don't share entities. The FK is in the database.
    @Column(name = "couple_user_id", nullable = false, updatable = false)
    private Long coupleUserId;

    @Column(name = "title", nullable = false, length = 120)
    private String title;

    // Vendor module's category. Null = no vendor needed.
    @Column(name = "vendor_category_id")
    private Long vendorCategoryId;

    // The couple's budget category its price counts in. Null = uncategorised.
    @Column(name = "budget_category_id")
    private Long budgetCategoryId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 20)
    private TaskStatus status = TaskStatus.NO_VENDOR;

    // Vendor module's package the couple selected.
    @Column(name = "selected_vendor_package_id")
    private Long selectedVendorPackageId;

    // Price snapshot when the package is selected, in LKR. Booking sets the agreed price later.
    @Column(name = "selected_price", precision = 12, scale = 2)
    private BigDecimal selectedPrice;

    @Column(name = "external_vendor_name", length = 120)
    private String externalVendorName;

    // Phone or email.
    @Column(name = "external_vendor_contact", length = 120)
    private String externalVendorContact;

    @Column(name = "external_price", precision = 12, scale = 2)
    private BigDecimal externalPrice;

    // Couple's own guess, never deducted from the budget.
    @Column(name = "estimated_cost", precision = 12, scale = 2)
    private BigDecimal estimatedCost;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Column(name = "display_order", nullable = false)
    private int displayOrder = 0;

    // True when copied from a task template.
    @Column(name = "is_default", nullable = false)
    private boolean defaultTask = false;
}

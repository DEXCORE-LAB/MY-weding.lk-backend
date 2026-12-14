package com.startmywedding.modules.task.dto.response;

import java.math.BigDecimal;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * The couple's budget at a glance (SMW-107). Money is LKR with 2 decimals; an empty sum is 0.00.
 * Only totalBudget, remaining and unallocated are null, and only while no total is set.
 */
public record BudgetSummaryResponse(
        @Schema(description = "null while the couple hasn't set it") BigDecimal totalBudget,
        @Schema(description = "All expenses, future paid dates included") BigDecimal spent,
        @Schema(description = "Selected package prices of tasks, CANCELLED left out") BigDecimal packageCommitments,
        @Schema(description = "External vendor prices (EXTERNAL_VENDOR, and COMPLETED that kept one)")
        BigDecimal externalVendorCommitments,
        @Schema(description = "packageCommitments + externalVendorCommitments") BigDecimal commitments,
        @Schema(description = "total - spent - commitments; may be negative; null without a total")
        BigDecimal remaining,
        @Schema(description = "Sum of the categories' planned amounts") BigDecimal plannedTotal,
        @Schema(description = "total - plannedTotal; negative means planned more than the total "
                + "(show a warning); null without a total") BigDecimal unallocated,
        @Schema(description = "remaining < 0; false without a total") boolean overBudget,
        @Schema(description = "unallocated < 0; false without a total") boolean overAllocated,
        @Schema(description = "Package and external prices of tasks with no budget category")
        BigDecimal uncategorisedCommitted,
        @Schema(description = "Every category, in the categories list order") List<CategorySummary> categories) {

    public record CategorySummary(
            Long id,
            String name,
            BigDecimal planned,
            @Schema(description = "This category's expenses") BigDecimal spent,
            @Schema(description = "Package (CANCELLED left out) and external prices of its tasks") BigDecimal committed,
            @Schema(description = "planned - spent - committed; may be negative") BigDecimal remaining) {
    }
}

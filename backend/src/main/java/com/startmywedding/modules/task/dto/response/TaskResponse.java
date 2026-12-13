package com.startmywedding.modules.task.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.startmywedding.modules.task.entity.TaskStatus;

// Ids only: the frontend already has the vendor and budget category names.
public record TaskResponse(
        Long id,
        String title,
        Long vendorCategoryId,
        Long budgetCategoryId,
        TaskStatus status,
        Long selectedVendorPackageId,
        BigDecimal selectedPrice,
        String externalVendorName,
        String externalVendorContact,
        BigDecimal externalPrice,
        BigDecimal estimatedCost,
        LocalDate dueDate,
        int displayOrder,
        boolean defaultTask) {
}

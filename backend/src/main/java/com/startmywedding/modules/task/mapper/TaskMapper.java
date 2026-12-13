package com.startmywedding.modules.task.mapper;

import com.startmywedding.modules.task.dto.response.TaskResponse;
import com.startmywedding.modules.task.entity.Task;

public final class TaskMapper {

    private TaskMapper() {
    }

    public static TaskResponse toResponse(Task task) {
        return new TaskResponse(
                task.getId(),
                task.getTitle(),
                task.getVendorCategoryId(),
                task.getBudgetCategoryId(),
                task.getStatus(),
                task.getSelectedVendorPackageId(),
                task.getSelectedPrice(),
                task.getExternalVendorName(),
                task.getExternalVendorContact(),
                task.getExternalPrice(),
                task.getEstimatedCost(),
                task.getDueDate(),
                task.getDisplayOrder(),
                task.isDefaultTask());
    }
}

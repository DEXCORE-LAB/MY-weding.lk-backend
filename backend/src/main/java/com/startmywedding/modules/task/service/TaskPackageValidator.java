package com.startmywedding.modules.task.service;

import org.springframework.stereotype.Component;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.modules.task.entity.Task;
import com.startmywedding.modules.task.entity.TaskStatus;
import com.startmywedding.modules.vendor.service.PackageForTask;
import com.startmywedding.modules.vendor.service.PackageLookup;
import com.startmywedding.modules.vendor.service.VendorQueryService;

/**
 * Decides if a task may take a vendor package (docs/design/task-model.md section 3).
 * TaskService has already checked that the task belongs to the couple.
 */
@Component
class TaskPackageValidator {

    private final PackageLookup packageLookup;
    private final VendorQueryService vendorQueryService;

    TaskPackageValidator(PackageLookup packageLookup, VendorQueryService vendorQueryService) {
        this.packageLookup = packageLookup;
        this.vendorQueryService = vendorQueryService;
    }

    /**
     * Returns the package if every rule passes, otherwise throws for the first one that fails.
     */
    PackageForTask check(Task task, Long coupleUserId, Long packageId) {
        if (task.getStatus() != TaskStatus.NO_VENDOR) {
            throw new BadRequestException(TaskErrorCodes.PACKAGE_CHANGE_NOT_ALLOWED_MESSAGE,
                    TaskErrorCodes.TASK_PACKAGE_CHANGE_NOT_ALLOWED);
        }

        // Empty also means "made for another couple", so the answer is the same 404
        PackageForTask found = packageLookup.findForTask(packageId, coupleUserId)
                .orElseThrow(() -> new ResourceNotFoundException(TaskErrorCodes.PACKAGE_NOT_FOUND));

        // A deleted package can still be marked published, so every flag counts
        if (!found.published() || found.deleted() || !found.vendorApproved()) {
            throw new BadRequestException(TaskErrorCodes.PACKAGE_NOT_AVAILABLE_MESSAGE,
                    TaskErrorCodes.PACKAGE_NOT_AVAILABLE);
        }

        if (task.getVendorCategoryId() == null) {
            throw new BadRequestException(TaskErrorCodes.TASK_WITHOUT_CATEGORY_MESSAGE,
                    TaskErrorCodes.PACKAGE_CATEGORY_MISMATCH);
        }
        if (!sameCategory(task.getVendorCategoryId(), found.vendorCategoryCode())) {
            throw new BadRequestException(TaskErrorCodes.CATEGORY_MISMATCH_MESSAGE,
                    TaskErrorCodes.PACKAGE_CATEGORY_MISMATCH);
        }
        return found;
    }

    // The task has the id, the package has the code. Only active categories are listed.
    private boolean sameCategory(Long vendorCategoryId, String vendorCategoryCode) {
        return vendorQueryService.listCategories().stream()
                .anyMatch(category -> category.id().equals(vendorCategoryId)
                        && category.code().equals(vendorCategoryCode));
    }
}

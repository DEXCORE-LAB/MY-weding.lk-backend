package com.startmywedding.modules.task.service;

import java.util.List;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.modules.task.dto.request.TaskRequest;
import com.startmywedding.modules.task.dto.request.TaskStatusRequest;
import com.startmywedding.modules.task.dto.response.TaskResponse;
import com.startmywedding.modules.task.entity.Task;
import com.startmywedding.modules.task.entity.TaskStatus;
import com.startmywedding.modules.task.mapper.TaskMapper;
import com.startmywedding.modules.task.repository.BudgetCategoryRepository;
import com.startmywedding.modules.task.repository.TaskRepository;
import com.startmywedding.modules.vendor.service.PackageForTask;
import com.startmywedding.modules.vendor.service.VendorQueryService;

/**
 * The couple's own tasks (SMW-107). Every method takes the logged-in couple's id, so another
 * couple's task or budget category is simply "not found".
 * The controller calls PlanningSetupService.ensureDefaults before any of these.
 */
@Service
@Transactional
public class TaskService {

    private static final Logger log = LoggerFactory.getLogger(TaskService.class);

    private final TaskRepository taskRepository;
    private final BudgetCategoryRepository budgetCategoryRepository;
    private final VendorQueryService vendorQueryService;
    private final TaskPackageValidator packageValidator;

    public TaskService(TaskRepository taskRepository, BudgetCategoryRepository budgetCategoryRepository,
            VendorQueryService vendorQueryService, TaskPackageValidator packageValidator) {
        this.taskRepository = taskRepository;
        this.budgetCategoryRepository = budgetCategoryRepository;
        this.vendorQueryService = vendorQueryService;
        this.packageValidator = packageValidator;
    }

    // Not paged: a couple has a few dozen tasks
    @Transactional(readOnly = true)
    public List<TaskResponse> list(Long coupleUserId, TaskStatus status) {
        List<Task> tasks = status == null
                ? taskRepository.findByCoupleUserIdOrderByDisplayOrderAscIdAsc(coupleUserId)
                : taskRepository.findByCoupleUserIdAndStatusOrderByDisplayOrderAscIdAsc(coupleUserId, status);
        return tasks.stream().map(TaskMapper::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public TaskResponse get(Long coupleUserId, Long taskId) {
        return TaskMapper.toResponse(findOwned(coupleUserId, taskId));
    }

    public TaskResponse create(Long coupleUserId, TaskRequest request) {
        checkBudgetCategory(coupleUserId, request.budgetCategoryId());
        checkVendorCategory(request.vendorCategoryId());

        Task task = new Task();
        task.setCoupleUserId(coupleUserId);
        applyEditableFields(task, request);
        task.setDisplayOrder(request.displayOrder() != null
                ? request.displayOrder()
                : taskRepository.findMaxDisplayOrder(coupleUserId) + 1);

        Task saved = taskRepository.save(task);
        log.info("Couple {} created task {}", coupleUserId, saved.getId());
        return TaskMapper.toResponse(saved);
    }

    // Replaces the editable fields only; status, package, price and external vendor stay as they are
    public TaskResponse update(Long coupleUserId, Long taskId, TaskRequest request) {
        Task task = findOwned(coupleUserId, taskId);

        boolean categoryChanges = !Objects.equals(task.getVendorCategoryId(), request.vendorCategoryId());
        if (categoryChanges && hasActivePackage(task)) {
            throw new BadRequestException(TaskErrorCodes.CATEGORY_LOCKED_MESSAGE, TaskErrorCodes.TASK_CATEGORY_LOCKED);
        }
        checkBudgetCategory(coupleUserId, request.budgetCategoryId());
        // An unchanged category is fine even if it was switched off later
        if (categoryChanges) {
            checkVendorCategory(request.vendorCategoryId());
        }

        applyEditableFields(task, request);
        if (request.displayOrder() != null) {
            task.setDisplayOrder(request.displayOrder());
        }
        return TaskMapper.toResponse(task);
    }

    // Default tasks too; only an active package blocks it
    public void delete(Long coupleUserId, Long taskId) {
        Task task = findOwned(coupleUserId, taskId);
        if (hasActivePackage(task)) {
            throw new BadRequestException(TaskErrorCodes.DELETE_NOT_ALLOWED_MESSAGE,
                    TaskErrorCodes.TASK_DELETE_NOT_ALLOWED);
        }
        taskRepository.delete(task);
        log.info("Couple {} deleted task {}", coupleUserId, taskId);
    }

    // The couple's status moves; booking and payment get their own entry point later
    public TaskResponse changeStatus(Long coupleUserId, Long taskId, TaskStatusRequest request) {
        Task task = findOwned(coupleUserId, taskId);
        TaskStatus from = task.getStatus();
        TaskStatus to = request.status();
        TaskStatusRules.checkCoupleMove(from, to, task.getSelectedVendorPackageId() != null);

        if (to == TaskStatus.EXTERNAL_VENDOR) {
            String name = trimToNull(request.externalVendorName());
            if (name == null) {
                throw new BadRequestException(TaskErrorCodes.NAME_REQUIRED_MESSAGE,
                        TaskErrorCodes.EXTERNAL_VENDOR_NAME_REQUIRED);
            }
            task.setExternalVendorName(name);
            task.setExternalVendorContact(trimToNull(request.externalVendorContact()));
            task.setExternalPrice(request.externalPrice());
        } else if (request.hasExternalFields()) {
            throw new BadRequestException(TaskErrorCodes.FIELDS_NOT_ALLOWED_MESSAGE,
                    TaskErrorCodes.EXTERNAL_VENDOR_FIELDS_NOT_ALLOWED);
        }

        if (to == TaskStatus.NO_VENDOR) {
            // Back to the start: no outside vendor, and a cancelled booking's package is let go
            clearExternalVendor(task);
            task.setSelectedVendorPackageId(null);
            task.setSelectedPrice(null);
        }
        // COMPLETED keeps whatever vendor details the task had
        task.setStatus(to);

        log.info("Couple {} moved task {} from {} to {}", coupleUserId, taskId, from, to);
        return TaskMapper.toResponse(task);
    }

    /**
     * For the booking module only: saves the package and its current price on the task.
     * The status doesn't change here, booking sets it in the same transaction.
     */
    public TaskResponse selectPackageForBooking(Long coupleUserId, Long taskId, Long packageId) {
        Task task = findOwned(coupleUserId, taskId);
        PackageForTask selected = packageValidator.check(task, coupleUserId, packageId);

        // A copy of the price, so later vendor edits don't change the budget
        task.setSelectedVendorPackageId(selected.id());
        task.setSelectedPrice(selected.price());

        log.info("Couple {} selected package {} for task {}", coupleUserId, selected.id(), taskId);
        return TaskMapper.toResponse(task);
    }

    private static void clearExternalVendor(Task task) {
        task.setExternalVendorName(null);
        task.setExternalVendorContact(null);
        task.setExternalPrice(null);
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private Task findOwned(Long coupleUserId, Long taskId) {
        return taskRepository.findByIdAndCoupleUserId(taskId, coupleUserId)
                .orElseThrow(() -> new ResourceNotFoundException(TaskErrorCodes.TASK_NOT_FOUND));
    }

    // A package that isn't CANCELLED (LP, 13 Dec)
    private static boolean hasActivePackage(Task task) {
        return task.getSelectedVendorPackageId() != null && task.getStatus() != TaskStatus.CANCELLED;
    }

    private void applyEditableFields(Task task, TaskRequest request) {
        task.setTitle(request.title().strip());
        task.setVendorCategoryId(request.vendorCategoryId());
        task.setBudgetCategoryId(request.budgetCategoryId());
        task.setEstimatedCost(request.estimatedCost());
        task.setDueDate(request.dueDate());
    }

    // The database can't stop a task pointing at another couple's category, so we check here
    private void checkBudgetCategory(Long coupleUserId, Long budgetCategoryId) {
        if (budgetCategoryId != null
                && budgetCategoryRepository.findByIdAndCoupleUserId(budgetCategoryId, coupleUserId).isEmpty()) {
            throw new ResourceNotFoundException(TaskErrorCodes.BUDGET_CATEGORY_NOT_FOUND);
        }
    }

    // Only the vendor module's public service, never its repository
    private void checkVendorCategory(Long vendorCategoryId) {
        if (vendorCategoryId == null) {
            return;
        }
        boolean active = vendorQueryService.listCategories().stream()
                .anyMatch(category -> category.id().equals(vendorCategoryId));
        if (!active) {
            throw new BadRequestException(TaskErrorCodes.UNKNOWN_VENDOR_CATEGORY_MESSAGE,
                    TaskErrorCodes.UNKNOWN_VENDOR_CATEGORY);
        }
    }
}

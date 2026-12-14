package com.startmywedding.modules.task.service;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.modules.task.dto.request.BudgetCategoryCreateRequest;
import com.startmywedding.modules.task.dto.request.BudgetCategoryUpdateRequest;
import com.startmywedding.modules.task.dto.response.BudgetCategoryResponse;
import com.startmywedding.modules.task.entity.BudgetCategory;
import com.startmywedding.modules.task.mapper.BudgetMapper;
import com.startmywedding.modules.task.repository.BudgetCategoryRepository;
import com.startmywedding.modules.task.repository.ExpenseRepository;

/**
 * The couple's budget categories (SMW-107). Every method takes the logged-in couple's id, so another
 * couple's category is simply "not found". Planned amounts may add up to more than the total (LP).
 * The controller calls PlanningSetupService.ensureDefaults before any of these.
 */
@Service
@Transactional
public class BudgetCategoryService {

    private static final Logger log = LoggerFactory.getLogger(BudgetCategoryService.class);

    // The unique key on (couple_user_id, name)
    static final String NAME_UNIQUE_KEY = "uk_budget_category_couple_name";

    private final BudgetCategoryRepository categoryRepository;
    private final ExpenseRepository expenseRepository;

    public BudgetCategoryService(BudgetCategoryRepository categoryRepository, ExpenseRepository expenseRepository) {
        this.categoryRepository = categoryRepository;
        this.expenseRepository = expenseRepository;
    }

    @Transactional(readOnly = true)
    public List<BudgetCategoryResponse> list(Long coupleUserId) {
        return categoryRepository.findByCoupleUserIdOrderByDisplayOrderAscIdAsc(coupleUserId).stream()
                .map(BudgetMapper::toResponse)
                .toList();
    }

    public BudgetCategoryResponse create(Long coupleUserId, BudgetCategoryCreateRequest request) {
        String name = request.name().strip();
        if (categoryRepository.existsByCoupleUserIdAndNameIgnoreCase(coupleUserId, name)) {
            throw nameTaken();
        }

        BudgetCategory category = new BudgetCategory();
        category.setCoupleUserId(coupleUserId);
        category.setName(name);
        if (request.plannedAmount() != null) {
            category.setPlannedAmount(request.plannedAmount());
        }
        category.setDisplayOrder(request.displayOrder() != null
                ? request.displayOrder()
                : categoryRepository.findMaxDisplayOrder(coupleUserId) + 1);

        BudgetCategory saved = saveCheckingName(category);
        log.info("Couple {} created budget category {}", coupleUserId, saved.getId());
        return BudgetMapper.toResponse(saved);
    }

    // Its own name again (or a case change of it) is fine
    public BudgetCategoryResponse update(Long coupleUserId, Long categoryId, BudgetCategoryUpdateRequest request) {
        BudgetCategory category = findOwned(coupleUserId, categoryId);
        String name = request.name().strip();
        if (categoryRepository.existsByCoupleUserIdAndNameIgnoreCaseAndIdNot(coupleUserId, name, categoryId)) {
            throw nameTaken();
        }

        category.setName(name);
        category.setPlannedAmount(request.plannedAmount());
        if (request.displayOrder() != null) {
            category.setDisplayOrder(request.displayOrder());
        }

        BudgetCategory saved = saveCheckingName(category);
        log.info("Couple {} updated budget category {}", coupleUserId, categoryId);
        return BudgetMapper.toResponse(saved);
    }

    // Its tasks become uncategorised (FK SET NULL); expenses block it
    public void delete(Long coupleUserId, Long categoryId) {
        // Row lock first, so an expense can't slip in between the check and the delete
        BudgetCategory category = categoryRepository.findForUpdateByIdAndCoupleUserId(categoryId, coupleUserId)
                .orElseThrow(BudgetCategoryService::notFound);
        if (expenseRepository.existsByBudgetCategoryId(categoryId)) {
            throw new BadRequestException(TaskErrorCodes.HAS_EXPENSES_MESSAGE, TaskErrorCodes.CATEGORY_HAS_EXPENSES);
        }
        categoryRepository.delete(category);
        categoryRepository.flush();
        log.info("Couple {} deleted budget category {}", coupleUserId, categoryId);
    }

    // Flushed now, so a name clash from a parallel request is caught here and not at commit
    private BudgetCategory saveCheckingName(BudgetCategory category) {
        try {
            return categoryRepository.saveAndFlush(category);
        } catch (DataIntegrityViolationException e) {
            if (isNameClash(e)) {
                throw nameTaken();
            }
            throw e;
        }
    }

    private static boolean isNameClash(DataIntegrityViolationException e) {
        String message = e.getMostSpecificCause().getMessage();
        return message != null && message.contains(NAME_UNIQUE_KEY);
    }

    private BudgetCategory findOwned(Long coupleUserId, Long categoryId) {
        return categoryRepository.findByIdAndCoupleUserId(categoryId, coupleUserId)
                .orElseThrow(BudgetCategoryService::notFound);
    }

    private static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException(TaskErrorCodes.BUDGET_CATEGORY_NOT_FOUND);
    }

    private static DuplicateResourceException nameTaken() {
        return new DuplicateResourceException(TaskErrorCodes.NAME_TAKEN_MESSAGE,
                TaskErrorCodes.BUDGET_CATEGORY_NAME_TAKEN);
    }
}

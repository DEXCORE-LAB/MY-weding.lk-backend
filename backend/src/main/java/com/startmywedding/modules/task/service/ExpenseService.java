package com.startmywedding.modules.task.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.modules.task.dto.request.ExpenseRequest;
import com.startmywedding.modules.task.dto.response.ExpenseResponse;
import com.startmywedding.modules.task.entity.Expense;
import com.startmywedding.modules.task.mapper.ExpenseMapper;
import com.startmywedding.modules.task.repository.BudgetCategoryRepository;
import com.startmywedding.modules.task.repository.ExpenseRepository;

/**
 * The couple's expenses (SMW-107). Every method takes the logged-in couple's id, so another
 * couple's expense or category is simply "not found".
 * The controller calls PlanningSetupService.ensureDefaults before any of these.
 */
@Service
@Transactional
public class ExpenseService {

    private static final Logger log = LoggerFactory.getLogger(ExpenseService.class);

    // MySQL puts a null paid_on last in DESC order; id breaks ties (newest added first)
    static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("paidOn"), Sort.Order.desc("id"));

    // The FK from expense to budget_category
    static final String CATEGORY_FOREIGN_KEY = "fk_expense_category";

    private final ExpenseRepository expenseRepository;
    private final BudgetCategoryRepository categoryRepository;

    public ExpenseService(ExpenseRepository expenseRepository, BudgetCategoryRepository categoryRepository) {
        this.expenseRepository = expenseRepository;
        this.categoryRepository = categoryRepository;
    }

    @Transactional(readOnly = true)
    public PageResponse<ExpenseResponse> list(Long coupleUserId, Long categoryId, int page, int size) {
        PageRequest pageable = PageRequest.of(page, size, NEWEST_FIRST);
        Page<Expense> expenses;
        if (categoryId == null) {
            expenses = expenseRepository.findByCoupleUserId(coupleUserId, pageable);
        } else {
            // A wrong id is a 404, not an empty page
            if (categoryRepository.findByIdAndCoupleUserId(categoryId, coupleUserId).isEmpty()) {
                throw categoryNotFound();
            }
            expenses = expenseRepository.findByCoupleUserIdAndBudgetCategoryId(coupleUserId, categoryId, pageable);
        }
        return PageResponse.from(expenses.map(ExpenseMapper::toResponse));
    }

    @Transactional(readOnly = true)
    public ExpenseResponse get(Long coupleUserId, Long expenseId) {
        return ExpenseMapper.toResponse(findOwned(coupleUserId, expenseId));
    }

    public ExpenseResponse create(Long coupleUserId, ExpenseRequest request) {
        lockCategory(coupleUserId, request.budgetCategoryId());

        Expense expense = new Expense();
        expense.setCoupleUserId(coupleUserId);
        applyFields(expense, request);

        Expense saved = saveCheckingCategory(expense);
        log.info("Couple {} added expense {}", coupleUserId, saved.getId());
        return ExpenseMapper.toResponse(saved);
    }

    // Full replace, like task PUT
    public ExpenseResponse update(Long coupleUserId, Long expenseId, ExpenseRequest request) {
        Expense expense = findOwned(coupleUserId, expenseId);
        lockCategory(coupleUserId, request.budgetCategoryId());

        applyFields(expense, request);
        Expense saved = saveCheckingCategory(expense);
        log.info("Couple {} updated expense {}", coupleUserId, expenseId);
        return ExpenseMapper.toResponse(saved);
    }

    public void delete(Long coupleUserId, Long expenseId) {
        expenseRepository.delete(findOwned(coupleUserId, expenseId));
        log.info("Couple {} deleted expense {}", coupleUserId, expenseId);
    }

    // FOR SHARE: a category delete in progress makes this wait, then it finds nothing (404)
    private void lockCategory(Long coupleUserId, Long categoryId) {
        if (categoryRepository.findForShareByIdAndCoupleUserId(categoryId, coupleUserId).isEmpty()) {
            throw categoryNotFound();
        }
    }

    // Safety net: the category vanished anyway, so the FK fails; same 404 as above
    private Expense saveCheckingCategory(Expense expense) {
        try {
            return expenseRepository.saveAndFlush(expense);
        } catch (DataIntegrityViolationException e) {
            String message = e.getMostSpecificCause().getMessage();
            if (message != null && message.contains(CATEGORY_FOREIGN_KEY)) {
                throw categoryNotFound();
            }
            throw e;
        }
    }

    private static void applyFields(Expense expense, ExpenseRequest request) {
        expense.setBudgetCategoryId(request.budgetCategoryId());
        expense.setTitle(request.title().strip());
        expense.setAmount(request.amount());
        expense.setPaidOn(request.paidOn());
        expense.setNote(request.note() == null || request.note().isBlank() ? null : request.note().strip());
    }

    private Expense findOwned(Long coupleUserId, Long expenseId) {
        return expenseRepository.findByIdAndCoupleUserId(expenseId, coupleUserId)
                .orElseThrow(() -> new ResourceNotFoundException(TaskErrorCodes.EXPENSE_NOT_FOUND));
    }

    private static ResourceNotFoundException categoryNotFound() {
        return new ResourceNotFoundException(TaskErrorCodes.BUDGET_CATEGORY_NOT_FOUND);
    }
}

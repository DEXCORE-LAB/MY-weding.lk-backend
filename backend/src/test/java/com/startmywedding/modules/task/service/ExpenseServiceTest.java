package com.startmywedding.modules.task.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.modules.task.dto.request.ExpenseRequest;
import com.startmywedding.modules.task.entity.BudgetCategory;
import com.startmywedding.modules.task.entity.Expense;
import com.startmywedding.modules.task.repository.BudgetCategoryRepository;
import com.startmywedding.modules.task.repository.ExpenseRepository;

// The FK safety net: the category vanished between the lock and the insert
@ExtendWith(MockitoExtension.class)
class ExpenseServiceTest {

    private static final long COUPLE_ID = 7L;
    private static final ExpenseRequest REQUEST =
            new ExpenseRequest(3L, "Poruwa items", new BigDecimal("12500.00"), null, null);

    @Mock
    private ExpenseRepository expenseRepository;

    @Mock
    private BudgetCategoryRepository categoryRepository;

    @InjectMocks
    private ExpenseService service;

    @Test
    void categoryForeignKeyErrorOnCreateIs404() {
        when(categoryRepository.findForShareByIdAndCoupleUserId(3L, COUPLE_ID)).thenReturn(Optional.of(category()));
        when(expenseRepository.saveAndFlush(any(Expense.class))).thenThrow(foreignKeyError("fk_expense_category"));

        assertThatThrownBy(() -> service.create(COUPLE_ID, REQUEST))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage(TaskErrorCodes.BUDGET_CATEGORY_NOT_FOUND);
    }

    @Test
    void categoryForeignKeyErrorOnUpdateIs404() {
        Expense existing = new Expense();
        existing.setId(12L);
        existing.setCoupleUserId(COUPLE_ID);
        when(expenseRepository.findByIdAndCoupleUserId(12L, COUPLE_ID)).thenReturn(Optional.of(existing));
        when(categoryRepository.findForShareByIdAndCoupleUserId(3L, COUPLE_ID)).thenReturn(Optional.of(category()));
        when(expenseRepository.saveAndFlush(existing)).thenThrow(foreignKeyError("fk_expense_category"));

        assertThatThrownBy(() -> service.update(COUPLE_ID, 12L, REQUEST))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage(TaskErrorCodes.BUDGET_CATEGORY_NOT_FOUND);
    }

    @Test
    void otherIntegrityErrorsAreRethrown() {
        DataIntegrityViolationException other = foreignKeyError("fk_expense_couple");
        when(categoryRepository.findForShareByIdAndCoupleUserId(3L, COUPLE_ID)).thenReturn(Optional.of(category()));
        when(expenseRepository.saveAndFlush(any(Expense.class))).thenThrow(other);

        assertThatThrownBy(() -> service.create(COUPLE_ID, REQUEST)).isSameAs(other);
    }

    // What MySQL says when the parent row is gone
    private static DataIntegrityViolationException foreignKeyError(String constraint) {
        return new DataIntegrityViolationException("could not execute statement",
                new SQLIntegrityConstraintViolationException("Cannot add or update a child row: a foreign key "
                        + "constraint fails (`start_my_wedding`.`expense`, CONSTRAINT `" + constraint + "` ...)"));
    }

    private static BudgetCategory category() {
        BudgetCategory category = new BudgetCategory();
        category.setId(3L);
        category.setCoupleUserId(COUPLE_ID);
        return category;
    }
}

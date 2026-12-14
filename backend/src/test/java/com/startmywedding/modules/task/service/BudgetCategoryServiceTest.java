package com.startmywedding.modules.task.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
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

import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.modules.task.dto.request.BudgetCategoryCreateRequest;
import com.startmywedding.modules.task.dto.request.BudgetCategoryUpdateRequest;
import com.startmywedding.modules.task.entity.BudgetCategory;
import com.startmywedding.modules.task.repository.BudgetCategoryRepository;
import com.startmywedding.modules.task.repository.ExpenseRepository;

// The unique-key fallback: two requests that both pass the name check at the same moment
@ExtendWith(MockitoExtension.class)
class BudgetCategoryServiceTest {

    private static final long COUPLE_ID = 7L;

    @Mock
    private BudgetCategoryRepository repository;

    @Mock
    private ExpenseRepository expenseRepository;

    @InjectMocks
    private BudgetCategoryService service;

    @Test
    void nameClashOnCreateIs409WithTheCode() {
        when(repository.existsByCoupleUserIdAndNameIgnoreCase(COUPLE_ID, "Henna")).thenReturn(false);
        when(repository.findMaxDisplayOrder(COUPLE_ID)).thenReturn(13);
        when(repository.saveAndFlush(any(BudgetCategory.class))).thenThrow(nameClash());

        assertThatThrownBy(() -> service.create(COUPLE_ID, new BudgetCategoryCreateRequest(" Henna ", null, null)))
                .isInstanceOfSatisfying(DuplicateResourceException.class,
                        e -> assertThat(e.getCode())
                                .isEqualTo(TaskErrorCodes.BUDGET_CATEGORY_NAME_TAKEN));
    }

    @Test
    void nameClashOnUpdateIs409WithTheCode() {
        when(repository.findByIdAndCoupleUserId(12L, COUPLE_ID)).thenReturn(Optional.of(category()));
        when(repository.existsByCoupleUserIdAndNameIgnoreCaseAndIdNot(COUPLE_ID, "Henna", 12L)).thenReturn(false);
        when(repository.saveAndFlush(any(BudgetCategory.class))).thenThrow(nameClash());

        assertThatThrownBy(() -> service.update(COUPLE_ID, 12L,
                new BudgetCategoryUpdateRequest("Henna", BigDecimal.ZERO, null)))
                .isInstanceOfSatisfying(DuplicateResourceException.class,
                        e -> assertThat(e.getCode())
                                .isEqualTo(TaskErrorCodes.BUDGET_CATEGORY_NAME_TAKEN));
    }

    @Test
    void otherIntegrityErrorsAreRethrown() {
        DataIntegrityViolationException fkError = new DataIntegrityViolationException("insert failed",
                new SQLIntegrityConstraintViolationException(
                        "Cannot add or update a child row: a foreign key constraint fails (fk_budget_category_couple)"));
        when(repository.existsByCoupleUserIdAndNameIgnoreCase(anyLong(), anyString())).thenReturn(false);
        when(repository.saveAndFlush(any(BudgetCategory.class))).thenThrow(fkError);

        assertThatThrownBy(() -> service.create(COUPLE_ID, new BudgetCategoryCreateRequest("Henna", null, 1)))
                .isSameAs(fkError);
    }

    // What MySQL says for a duplicate key
    private static DataIntegrityViolationException nameClash() {
        return new DataIntegrityViolationException("could not execute statement",
                new SQLIntegrityConstraintViolationException(
                        "Duplicate entry '7-henna' for key 'budget_category.uk_budget_category_couple_name'"));
    }

    private static BudgetCategory category() {
        BudgetCategory category = new BudgetCategory();
        category.setId(12L);
        category.setCoupleUserId(COUPLE_ID);
        category.setName("Old name");
        return category;
    }
}

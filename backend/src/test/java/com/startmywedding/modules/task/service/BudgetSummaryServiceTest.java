package com.startmywedding.modules.task.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.startmywedding.modules.task.dto.response.BudgetSummaryResponse;
import com.startmywedding.modules.task.dto.response.BudgetSummaryResponse.CategorySummary;
import com.startmywedding.modules.task.entity.BudgetCategory;
import com.startmywedding.modules.task.entity.CoupleBudget;
import com.startmywedding.modules.task.repository.BudgetCategoryRepository;
import com.startmywedding.modules.task.repository.CategoryAmount;
import com.startmywedding.modules.task.repository.CoupleBudgetRepository;
import com.startmywedding.modules.task.repository.ExpenseRepository;
import com.startmywedding.modules.task.repository.TaskRepository;

// LP's formula on hand-made sums, no database
@ExtendWith(MockitoExtension.class)
class BudgetSummaryServiceTest {

    private static final long COUPLE_ID = 7L;

    @Mock
    private CoupleBudgetRepository budgetRepository;

    @Mock
    private BudgetCategoryRepository categoryRepository;

    @Mock
    private ExpenseRepository expenseRepository;

    @Mock
    private TaskRepository taskRepository;

    @InjectMocks
    private BudgetSummaryService service;

    @BeforeEach
    void twoCategories() {
        // Venue planned 600,000, Decor planned 300,000
        when(categoryRepository.findByCoupleUserIdOrderByDisplayOrderAscIdAsc(COUPLE_ID))
                .thenReturn(List.of(category(1L, "Venue", "600000.00"), category(2L, "Decor", "300000.00")));
    }

    @Test
    void everyNumberFollowsTheFormula() {
        total("1000000.00");
        when(expenseRepository.sumAmountsByCategory(COUPLE_ID)).thenReturn(List.of(row(1L, "50000.00")));
        when(taskRepository.sumSelectedPricesByCategory(COUPLE_ID))
                .thenReturn(List.of(row(1L, "400000.00"), row(null, "70000.00")));
        when(taskRepository.sumExternalPricesByCategory(COUPLE_ID))
                .thenReturn(List.of(row(2L, "40000.00"), row(null, "5000.00")));

        BudgetSummaryResponse summary = service.summary(COUPLE_ID);

        assertThat(summary.totalBudget()).isEqualByComparingTo("1000000.00");
        assertThat(summary.spent()).isEqualByComparingTo("50000.00");
        assertThat(summary.packageCommitments()).isEqualByComparingTo("470000.00");
        assertThat(summary.externalVendorCommitments()).isEqualByComparingTo("45000.00");
        assertThat(summary.commitments()).isEqualByComparingTo("515000.00");
        // 1,000,000 - 50,000 - 515,000
        assertThat(summary.remaining()).isEqualByComparingTo("435000.00");
        assertThat(summary.plannedTotal()).isEqualByComparingTo("900000.00");
        assertThat(summary.unallocated()).isEqualByComparingTo("100000.00");
        assertThat(summary.overBudget()).isFalse();
        assertThat(summary.overAllocated()).isFalse();
        // The null-category rows: 70,000 + 5,000
        assertThat(summary.uncategorisedCommitted()).isEqualByComparingTo("75000.00");

        CategorySummary venue = summary.categories().get(0);
        assertThat(venue.spent()).isEqualByComparingTo("50000.00");
        assertThat(venue.committed()).isEqualByComparingTo("400000.00");
        assertThat(venue.remaining()).isEqualByComparingTo("150000.00");
        CategorySummary decor = summary.categories().get(1);
        assertThat(decor.spent()).isEqualByComparingTo("0.00");
        assertThat(decor.committed()).isEqualByComparingTo("40000.00");
        assertThat(decor.remaining()).isEqualByComparingTo("260000.00");
    }

    @Test
    void negativesSetBothFlags() {
        // Planned 900,000 > total 500,000; spent + commitments 700,000 > total
        total("500000.00");
        when(expenseRepository.sumAmountsByCategory(COUPLE_ID)).thenReturn(List.of(row(2L, "350000.00")));
        when(taskRepository.sumSelectedPricesByCategory(COUPLE_ID)).thenReturn(List.of(row(2L, "350000.00")));
        when(taskRepository.sumExternalPricesByCategory(COUPLE_ID)).thenReturn(List.of());

        BudgetSummaryResponse summary = service.summary(COUPLE_ID);

        assertThat(summary.remaining()).isEqualByComparingTo("-200000.00");
        assertThat(summary.unallocated()).isEqualByComparingTo("-400000.00");
        assertThat(summary.overBudget()).isTrue();
        assertThat(summary.overAllocated()).isTrue();
        // Decor: 300,000 - 350,000 - 350,000
        assertThat(summary.categories().get(1).remaining()).isEqualByComparingTo("-400000.00");
    }

    @Test
    void plannedEqualToTheTotalIsNotOverAllocated() {
        total("900000.00");
        noSums();

        BudgetSummaryResponse summary = service.summary(COUPLE_ID);

        assertThat(summary.unallocated()).isEqualByComparingTo("0.00");
        assertThat(summary.overAllocated()).isFalse();
        assertThat(summary.overBudget()).isFalse();
    }

    @Test
    void withoutATotalOnlyTheTotalBasedValuesAreNull() {
        when(budgetRepository.findByCoupleUserId(COUPLE_ID)).thenReturn(Optional.empty());
        noSums();

        BudgetSummaryResponse summary = service.summary(COUPLE_ID);

        assertThat(summary.totalBudget()).isNull();
        assertThat(summary.remaining()).isNull();
        assertThat(summary.unallocated()).isNull();
        assertThat(summary.overBudget()).isFalse();
        assertThat(summary.overAllocated()).isFalse();
        assertThat(summary.plannedTotal()).isEqualByComparingTo("900000.00");
        assertThat(summary.categories().get(0).remaining()).isEqualByComparingTo("600000.00");
    }

    @Test
    void emptySumsAreZeroWithTwoDecimals() {
        total("0.00");
        noSums();

        BudgetSummaryResponse summary = service.summary(COUPLE_ID);

        for (BigDecimal amount : List.of(summary.spent(), summary.packageCommitments(),
                summary.externalVendorCommitments(), summary.commitments(), summary.uncategorisedCommitted(),
                summary.categories().get(0).spent(), summary.categories().get(0).committed())) {
            assertThat(amount.toPlainString()).isEqualTo("0.00");
        }
    }

    private void total(String amount) {
        CoupleBudget budget = new CoupleBudget();
        budget.setCoupleUserId(COUPLE_ID);
        budget.setTotalBudget(new BigDecimal(amount));
        when(budgetRepository.findByCoupleUserId(COUPLE_ID)).thenReturn(Optional.of(budget));
    }

    private void noSums() {
        when(expenseRepository.sumAmountsByCategory(COUPLE_ID)).thenReturn(List.of());
        when(taskRepository.sumSelectedPricesByCategory(COUPLE_ID)).thenReturn(List.of());
        when(taskRepository.sumExternalPricesByCategory(COUPLE_ID)).thenReturn(List.of());
    }

    private static BudgetCategory category(Long id, String name, String planned) {
        BudgetCategory category = new BudgetCategory();
        category.setId(id);
        category.setCoupleUserId(COUPLE_ID);
        category.setName(name);
        category.setPlannedAmount(new BigDecimal(planned));
        return category;
    }

    private static CategoryAmount row(Long categoryId, String total) {
        return new CategoryAmount() {
            @Override
            public Long getBudgetCategoryId() {
                return categoryId;
            }

            @Override
            public BigDecimal getTotal() {
                return new BigDecimal(total);
            }
        };
    }
}

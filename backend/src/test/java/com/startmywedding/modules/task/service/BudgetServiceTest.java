package com.startmywedding.modules.task.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import com.startmywedding.modules.task.entity.CoupleBudget;
import com.startmywedding.modules.task.repository.CoupleBudgetRepository;

// The insert race of PUT /budget, which a real database can't produce on demand
@ExtendWith(MockitoExtension.class)
class BudgetServiceTest {

    private static final long COUPLE_ID = 7L;
    private static final BigDecimal TOTAL = new BigDecimal("2500000.00");

    @Mock
    private CoupleBudgetRepository repository;

    @InjectMocks
    private BudgetService service;

    @Test
    void firstPutInsertsTheRow() {
        when(repository.findByCoupleUserId(COUPLE_ID)).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any(CoupleBudget.class))).thenAnswer(call -> call.getArgument(0));

        assertThat(service.setTotal(COUPLE_ID, TOTAL).totalBudget()).isEqualByComparingTo(TOTAL);
        verify(repository, never()).save(any());
    }

    @Test
    void laterPutUpdatesTheRow() {
        CoupleBudget existing = budget("100.00");
        when(repository.findByCoupleUserId(COUPLE_ID)).thenReturn(Optional.of(existing));
        when(repository.save(existing)).thenReturn(existing);

        assertThat(service.setTotal(COUPLE_ID, TOTAL).totalBudget()).isEqualByComparingTo(TOTAL);
        assertThat(existing.getTotalBudget()).isEqualByComparingTo(TOTAL);
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void lostInsertRaceUpdatesTheWinnersRow() {
        CoupleBudget winner = budget("100.00");
        when(repository.findByCoupleUserId(COUPLE_ID)).thenReturn(Optional.empty()).thenReturn(Optional.of(winner));
        when(repository.saveAndFlush(any(CoupleBudget.class)))
                .thenThrow(new DataIntegrityViolationException("Duplicate entry for key 'uk_couple_budget_couple'"));
        when(repository.save(winner)).thenReturn(winner);

        assertThat(service.setTotal(COUPLE_ID, TOTAL).totalBudget()).isEqualByComparingTo(TOTAL);
        assertThat(winner.getTotalBudget()).isEqualByComparingTo(TOTAL);
    }

    @Test
    void otherIntegrityErrorsAreRethrown() {
        DataIntegrityViolationException fkError = new DataIntegrityViolationException("fk_couple_budget_couple");
        when(repository.findByCoupleUserId(COUPLE_ID)).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any(CoupleBudget.class))).thenThrow(fkError);

        assertThatThrownBy(() -> service.setTotal(COUPLE_ID, TOTAL)).isSameAs(fkError);
        verify(repository, never()).save(any());
    }

    @Test
    void getIsNullWithoutARow() {
        when(repository.findByCoupleUserId(COUPLE_ID)).thenReturn(Optional.empty());
        assertThat(service.get(COUPLE_ID).totalBudget()).isNull();
    }

    private static CoupleBudget budget(String total) {
        CoupleBudget budget = new CoupleBudget();
        budget.setCoupleUserId(COUPLE_ID);
        budget.setTotalBudget(new BigDecimal(total));
        return budget;
    }
}

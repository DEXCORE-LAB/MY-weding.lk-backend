package com.startmywedding.modules.task.service;

import java.math.BigDecimal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.modules.task.dto.response.BudgetResponse;
import com.startmywedding.modules.task.entity.CoupleBudget;
import com.startmywedding.modules.task.mapper.BudgetMapper;
import com.startmywedding.modules.task.repository.CoupleBudgetRepository;

/**
 * The couple's total budget (SMW-107). No row = not set; once set it can only change (LP).
 * The controller calls PlanningSetupService.ensureDefaults before any of these.
 */
@Service
public class BudgetService {

    private static final Logger log = LoggerFactory.getLogger(BudgetService.class);

    private final CoupleBudgetRepository budgetRepository;

    public BudgetService(CoupleBudgetRepository budgetRepository) {
        this.budgetRepository = budgetRepository;
    }

    @Transactional(readOnly = true)
    public BudgetResponse get(Long coupleUserId) {
        return BudgetMapper.toResponse(budgetRepository.findByCoupleUserId(coupleUserId).orElse(null));
    }

    // No outer transaction on purpose: after a lost insert race we need a fresh one to update the winner's row
    @Transactional(propagation = Propagation.NEVER)
    public BudgetResponse setTotal(Long coupleUserId, BigDecimal totalBudget) {
        var existing = budgetRepository.findByCoupleUserId(coupleUserId);
        if (existing.isPresent()) {
            return update(existing.get(), totalBudget);
        }

        CoupleBudget budget = new CoupleBudget();
        budget.setCoupleUserId(coupleUserId);
        budget.setTotalBudget(totalBudget);
        try {
            CoupleBudget saved = budgetRepository.saveAndFlush(budget);
            log.info("Couple {} set the total budget", coupleUserId);
            return BudgetMapper.toResponse(saved);
        } catch (DataIntegrityViolationException e) {
            // Another PUT created the row first; any other integrity problem is a real error
            CoupleBudget winner = budgetRepository.findByCoupleUserId(coupleUserId).orElseThrow(() -> e);
            log.debug("Budget row for couple {} was created by another request, updating it", coupleUserId);
            return update(winner, totalBudget);
        }
    }

    private BudgetResponse update(CoupleBudget budget, BigDecimal totalBudget) {
        budget.setTotalBudget(totalBudget);
        CoupleBudget saved = budgetRepository.save(budget);
        log.info("Couple {} changed the total budget", saved.getCoupleUserId());
        return BudgetMapper.toResponse(saved);
    }
}

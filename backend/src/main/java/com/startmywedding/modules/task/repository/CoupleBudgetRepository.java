package com.startmywedding.modules.task.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.startmywedding.modules.task.entity.CoupleBudget;

/**
 * Only the task module uses this. Empty means the couple hasn't set a budget yet.
 */
public interface CoupleBudgetRepository extends JpaRepository<CoupleBudget, Long> {

    Optional<CoupleBudget> findByCoupleUserId(Long coupleUserId);
}

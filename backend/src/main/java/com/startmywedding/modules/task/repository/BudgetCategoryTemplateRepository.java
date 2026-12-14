package com.startmywedding.modules.task.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.startmywedding.modules.task.entity.BudgetCategoryTemplate;

/**
 * Only the task module uses this. Templates are seed data from Flyway.
 */
public interface BudgetCategoryTemplateRepository extends JpaRepository<BudgetCategoryTemplate, Long> {

    List<BudgetCategoryTemplate> findAllByOrderByDisplayOrderAsc();
}

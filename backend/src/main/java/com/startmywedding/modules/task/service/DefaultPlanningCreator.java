package com.startmywedding.modules.task.service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.modules.task.entity.BudgetCategory;
import com.startmywedding.modules.task.entity.BudgetCategoryTemplate;
import com.startmywedding.modules.task.entity.CouplePlanningSetup;
import com.startmywedding.modules.task.entity.Task;
import com.startmywedding.modules.task.entity.TaskTemplate;
import com.startmywedding.modules.task.repository.BudgetCategoryRepository;
import com.startmywedding.modules.task.repository.BudgetCategoryTemplateRepository;
import com.startmywedding.modules.task.repository.CouplePlanningSetupRepository;
import com.startmywedding.modules.task.repository.TaskRepository;
import com.startmywedding.modules.task.repository.TaskTemplateRepository;

/**
 * Copies the templates into one couple's categories and tasks, in one transaction.
 * Only PlanningSetupService calls this; it handles the "someone else was first" case.
 */
@Component
class DefaultPlanningCreator {

    private static final Logger log = LoggerFactory.getLogger(DefaultPlanningCreator.class);

    private final CouplePlanningSetupRepository setupRepository;
    private final BudgetCategoryTemplateRepository categoryTemplateRepository;
    private final BudgetCategoryRepository categoryRepository;
    private final TaskTemplateRepository taskTemplateRepository;
    private final TaskRepository taskRepository;

    DefaultPlanningCreator(CouplePlanningSetupRepository setupRepository,
            BudgetCategoryTemplateRepository categoryTemplateRepository,
            BudgetCategoryRepository categoryRepository,
            TaskTemplateRepository taskTemplateRepository,
            TaskRepository taskRepository) {
        this.setupRepository = setupRepository;
        this.categoryTemplateRepository = categoryTemplateRepository;
        this.categoryRepository = categoryRepository;
        this.taskTemplateRepository = taskTemplateRepository;
        this.taskRepository = taskRepository;
    }

    // Throws DataIntegrityViolationException if the marker already exists; nothing is saved then.
    @Transactional
    void create(Long coupleUserId) {
        // Marker first and flushed now, so a second request waits on the unique key right here
        CouplePlanningSetup marker = new CouplePlanningSetup();
        marker.setCoupleUserId(coupleUserId);
        setupRepository.saveAndFlush(marker);

        Map<String, Long> categoryIdByCode = new HashMap<>();
        List<BudgetCategoryTemplate> categoryTemplates = categoryTemplateRepository.findAllByOrderByDisplayOrderAsc();
        for (BudgetCategoryTemplate template : categoryTemplates) {
            BudgetCategory category = new BudgetCategory();
            category.setCoupleUserId(coupleUserId);
            category.setName(template.getName());
            category.setDisplayOrder(template.getDisplayOrder());
            categoryIdByCode.put(template.getCode(), categoryRepository.save(category).getId());
        }

        List<TaskTemplate> taskTemplates = taskTemplateRepository.findAllByOrderByDisplayOrderAsc();
        List<Task> tasks = taskTemplates.stream().map(template -> {
            Task task = new Task();
            task.setCoupleUserId(coupleUserId);
            task.setTitle(template.getTitle());
            task.setVendorCategoryId(template.getVendorCategoryId());
            // No code (guest list, seating) = no category
            task.setBudgetCategoryId(template.getBudgetCategoryCode() == null
                    ? null : categoryIdByCode.get(template.getBudgetCategoryCode()));
            task.setDisplayOrder(template.getDisplayOrder());
            task.setDefaultTask(true);
            return task;
        }).toList();
        taskRepository.saveAll(tasks);

        log.info("Created planning defaults for couple {}: {} categories, {} tasks",
                coupleUserId, categoryTemplates.size(), tasks.size());
    }
}

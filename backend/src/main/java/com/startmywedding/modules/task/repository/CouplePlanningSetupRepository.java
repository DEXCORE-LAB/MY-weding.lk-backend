package com.startmywedding.modules.task.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.startmywedding.modules.task.entity.CouplePlanningSetup;

/**
 * Only the task module uses this. A row means the couple's defaults exist.
 */
public interface CouplePlanningSetupRepository extends JpaRepository<CouplePlanningSetup, Long> {

    boolean existsByCoupleUserId(Long coupleUserId);
}

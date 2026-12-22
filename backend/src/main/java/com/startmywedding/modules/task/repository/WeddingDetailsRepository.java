package com.startmywedding.modules.task.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.startmywedding.modules.task.entity.WeddingDetails;

/**
 * Only the task module uses this. Empty means the couple hasn't saved any wedding details yet.
 */
public interface WeddingDetailsRepository extends JpaRepository<WeddingDetails, Long> {

    Optional<WeddingDetails> findByCoupleUserId(Long coupleUserId);
}

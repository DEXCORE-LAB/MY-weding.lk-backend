package com.startmywedding.modules.task.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.startmywedding.modules.task.entity.WeddingDetails;

import jakarta.persistence.LockModeType;

/**
 * Only the task module uses this. Empty means the couple hasn't saved any wedding details yet.
 */
public interface WeddingDetailsRepository extends JpaRepository<WeddingDetails, Long> {

    Optional<WeddingDetails> findByCoupleUserId(Long coupleUserId);

    // Same, but locks the row until the transaction ends: a date change and a booking request wait for each other
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from WeddingDetails w where w.coupleUserId = :coupleUserId")
    Optional<WeddingDetails> findByCoupleUserIdForUpdate(@Param("coupleUserId") Long coupleUserId);
}

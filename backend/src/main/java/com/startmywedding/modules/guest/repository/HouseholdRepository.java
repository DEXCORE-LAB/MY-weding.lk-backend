package com.startmywedding.modules.guest.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.startmywedding.modules.guest.entity.Household;

/**
 * Only the guest module uses this.
 */
public interface HouseholdRepository extends JpaRepository<Household, Long> {

    List<Household> findByCoupleUserIdOrderByNameAsc(Long coupleUserId);
}

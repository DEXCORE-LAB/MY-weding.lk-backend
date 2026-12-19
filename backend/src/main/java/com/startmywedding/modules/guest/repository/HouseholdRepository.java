package com.startmywedding.modules.guest.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.startmywedding.modules.guest.entity.Household;

/**
 * Only the guest module uses this.
 */
public interface HouseholdRepository extends JpaRepository<Household, Long> {

    List<Household> findByCoupleUserIdOrderByNameAsc(Long coupleUserId);

    // Id breaks ties, since two households can share a name.
    List<Household> findByCoupleUserIdOrderByNameAscIdAsc(Long coupleUserId);

    // Empty for another couple's household, so the API answers 404.
    Optional<Household> findByIdAndCoupleUserId(Long id, Long coupleUserId);

    long countByCoupleUserId(Long coupleUserId);

    boolean existsByIdAndCoupleUserId(Long id, Long coupleUserId);
}

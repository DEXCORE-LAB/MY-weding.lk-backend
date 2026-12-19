package com.startmywedding.modules.guest.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.startmywedding.modules.guest.entity.Guest;
import com.startmywedding.modules.guest.entity.RsvpStatus;

/**
 * Only the guest module uses this.
 */
public interface GuestRepository extends JpaRepository<Guest, Long> {

    // Household is fetched too, so the list can show it without extra queries.
    @Query("""
            select g from Guest g join fetch g.household h
            where h.coupleUserId = :coupleUserId
            order by h.name, g.fullName
            """)
    List<Guest> findByCoupleUserId(@Param("coupleUserId") Long coupleUserId);

    @Query("""
            select g from Guest g join fetch g.household h
            where h.coupleUserId = :coupleUserId and g.rsvpStatus = :status
            order by h.name, g.fullName
            """)
    List<Guest> findByCoupleUserIdAndRsvpStatus(@Param("coupleUserId") Long coupleUserId,
            @Param("status") RsvpStatus status);

    List<Guest> findByHouseholdIdOrderByFullNameAsc(Long householdId);

    long countByHouseholdId(Long householdId);

    // One row per household that has guests, for the household list.
    @Query("""
            select g.household.id as householdId, count(g) as guestCount from Guest g
            where g.household.coupleUserId = :coupleUserId
            group by g.household.id
            """)
    List<HouseholdGuestCount> countPerHousehold(@Param("coupleUserId") Long coupleUserId);
}

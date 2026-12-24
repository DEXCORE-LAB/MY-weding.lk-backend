package com.startmywedding.modules.guest.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.startmywedding.modules.guest.entity.Guest;
import com.startmywedding.modules.guest.entity.GuestSide;
import com.startmywedding.modules.guest.entity.RsvpStatus;

/**
 * Only the guest module uses this.
 */
public interface GuestRepository extends JpaRepository<Guest, Long> {

    // Household is fetched too, so the list can show it without extra queries.
    @Query("""
            select g from Guest g join fetch g.household h
            where h.coupleUserId = :coupleUserId
            order by h.name, g.fullName, g.id
            """)
    List<Guest> findByCoupleUserId(@Param("coupleUserId") Long coupleUserId);

    @Query("""
            select g from Guest g join fetch g.household h
            where h.coupleUserId = :coupleUserId and g.rsvpStatus = :status
            order by h.name, g.fullName
            """)
    List<Guest> findByCoupleUserIdAndRsvpStatus(@Param("coupleUserId") Long coupleUserId,
            @Param("status") RsvpStatus status);

    // Then by id, so guests with the same name always keep the same order.
    @Query("""
            select g from Guest g
            where g.household.id = :householdId
            order by g.fullName, g.id
            """)
    List<Guest> findByHouseholdIdOrderByFullNameAsc(@Param("householdId") Long householdId);

    long countByHouseholdId(Long householdId);

    // One row per household that has guests, for the household list.
    @Query("""
            select g.household.id as householdId, count(g) as guestCount from Guest g
            where g.household.coupleUserId = :coupleUserId
            group by g.household.id
            """)
    List<HouseholdGuestCount> countPerHousehold(@Param("coupleUserId") Long coupleUserId);

    // One row per status the couple's guests have, for the summary.
    @Query("""
            select g.rsvpStatus as status, count(g) as total from Guest g
            where g.household.coupleUserId = :coupleUserId
            group by g.rsvpStatus
            """)
    List<RsvpStatusCount> countPerStatus(@Param("coupleUserId") Long coupleUserId);

    // Empty for another couple's guest, so the API answers 404.
    @Query("""
            select g from Guest g join fetch g.household h
            where g.id = :id and h.coupleUserId = :coupleUserId
            """)
    Optional<Guest> findByIdAndCoupleUserId(@Param("id") Long id, @Param("coupleUserId") Long coupleUserId);

    // Null filters are skipped. search must already be escaped with '!' and wrapped in %.
    @Query(value = """
            select g from Guest g join fetch g.household h
            where h.coupleUserId = :coupleUserId
              and (:householdId is null or h.id = :householdId)
              and (:side is null or g.side = :side)
              and (:status is null or g.rsvpStatus = :status)
              and (:search is null or g.fullName like :search escape '!'
                   or g.phone like :search escape '!' or g.email like :search escape '!')
            order by h.name, g.fullName, g.id
            """, countQuery = """
            select count(g) from Guest g join g.household h
            where h.coupleUserId = :coupleUserId
              and (:householdId is null or h.id = :householdId)
              and (:side is null or g.side = :side)
              and (:status is null or g.rsvpStatus = :status)
              and (:search is null or g.fullName like :search escape '!'
                   or g.phone like :search escape '!' or g.email like :search escape '!')
            """)
    Page<Guest> search(@Param("coupleUserId") Long coupleUserId, @Param("householdId") Long householdId,
            @Param("side") GuestSide side, @Param("status") RsvpStatus status, @Param("search") String search,
            Pageable pageable);
}

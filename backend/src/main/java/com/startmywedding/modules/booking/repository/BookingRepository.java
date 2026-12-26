package com.startmywedding.modules.booking.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.startmywedding.modules.booking.entity.Booking;
import com.startmywedding.modules.booking.entity.BookingStatus;

import jakarta.persistence.LockModeType;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    // Empty for another couple's booking, so the API answers 404
    Optional<Booking> findByIdAndCoupleUserId(Long id, Long coupleUserId);

    Optional<Booking> findByIdAndVendorId(Long id, Long vendorId);

    List<Booking> findByCoupleUserIdOrderByCreatedAtDescIdDesc(Long coupleUserId);

    // If the couple has any booking in these statuses (BookingDirectory)
    boolean existsByCoupleUserIdAndStatusIn(Long coupleUserId, Collection<BookingStatus> statuses);

    // Every status, newest first
    @Query("""
            select b from Booking b
            where b.vendorId = :vendorId
            order by b.createdAt desc, b.id desc
            """)
    Page<Booking> findForVendor(@Param("vendorId") Long vendorId, Pageable pageable);

    // Only these statuses (e.g. the Past tab: REJECTED, CANCELLED, COMPLETED); never pass an empty list
    @Query("""
            select b from Booking b
            where b.vendorId = :vendorId
              and b.status in :statuses
            order by b.createdAt desc, b.id desc
            """)
    Page<Booking> findForVendorByStatuses(@Param("vendorId") Long vendorId,
            @Param("statuses") Collection<BookingStatus> statuses, Pageable pageable);

    // Row lock for every status change, so two changes at once can't both win
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Booking b where b.id = :id")
    Optional<Booking> findByIdForUpdate(@Param("id") Long id);

    // A couple's bookings in these statuses, locked (wedding date changes)
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select b from Booking b
            where b.coupleUserId = :coupleUserId and b.status in :statuses
            order by b.id
            """)
    List<Booking> findByCoupleAndStatusForUpdate(@Param("coupleUserId") Long coupleUserId,
            @Param("statuses") List<BookingStatus> statuses);

    @Query("""
            select count(b) > 0 from Booking b
            where b.coupleUserId = :coupleUserId and b.packageId = :packageId
              and b.status in (com.startmywedding.modules.booking.entity.BookingStatus.PENDING,
                               com.startmywedding.modules.booking.entity.BookingStatus.ACCEPTED,
                               com.startmywedding.modules.booking.entity.BookingStatus.CONFIRMED)
            """)
    boolean existsActiveForPackage(@Param("coupleUserId") Long coupleUserId, @Param("packageId") Long packageId);

    // SMW-134: did this couple ever send this vendor a request, in any status
    boolean existsByVendorIdAndCoupleUserId(Long vendorId, Long coupleUserId);

    // SMW-134: each couple's latest request to this vendor (one row per couple), newest first
    @Query("""
            select b from Booking b
            where b.vendorId = :vendorId
              and b.id = (select max(b2.id) from Booking b2
                          where b2.vendorId = :vendorId and b2.coupleUserId = b.coupleUserId)
            order by b.createdAt desc, b.id desc
            """)
    List<Booking> findLatestPerCoupleForVendor(@Param("vendorId") Long vendorId);
}

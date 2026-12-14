package com.startmywedding.modules.vendor.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.startmywedding.modules.vendor.entity.District;
import com.startmywedding.modules.vendor.entity.Vendor;
import com.startmywedding.modules.vendor.entity.VendorCategory;
import com.startmywedding.modules.vendor.entity.VendorStatus;

import jakarta.persistence.LockModeType;

/**
 * Only the vendor module uses this.
 */
public interface VendorRepository extends JpaRepository<Vendor, Long> {

    // Public directory. A null filter means "any". Category is fetched to avoid one query per vendor.
    // Price filters use the starting price (lowest public, published package); vendors without one drop out.
    @Query(value = """
            select v from Vendor v join fetch v.category c
            where v.status = com.startmywedding.modules.vendor.entity.VendorStatus.APPROVED
              and (:categoryCode is null or c.code = :categoryCode)
              and (:district is null or v.district = :district)
              and (:minPrice is null or (""" + STARTING_PRICE + """
            ) >= :minPrice)
              and (:maxPrice is null or (""" + STARTING_PRICE + """
            ) <= :maxPrice)
            """,
            countQuery = """
            select count(v) from Vendor v join v.category c
            where v.status = com.startmywedding.modules.vendor.entity.VendorStatus.APPROVED
              and (:categoryCode is null or c.code = :categoryCode)
              and (:district is null or v.district = :district)
              and (:minPrice is null or (""" + STARTING_PRICE + """
            ) >= :minPrice)
              and (:maxPrice is null or (""" + STARTING_PRICE + """
            ) <= :maxPrice)
            """)
    Page<Vendor> findApproved(@Param("categoryCode") String categoryCode,
                              @Param("district") District district,
                              @Param("minPrice") BigDecimal minPrice,
                              @Param("maxPrice") BigDecimal maxPrice,
                              Pageable pageable);

    // Same rule as VendorPackageRepository.findStartingPrices. Deleted packages are skipped by @SQLRestriction.
    String STARTING_PRICE = """
            select min(p.price) from VendorPackage p
            where p.vendor = v
              and p.visibility = com.startmywedding.modules.vendor.entity.PackageVisibility.PUBLIC
              and p.status = com.startmywedding.modules.vendor.entity.PackageStatus.PUBLISHED
            """;

    @Query("""
            select v from Vendor v join fetch v.category
            where v.id = :id and v.status = com.startmywedding.modules.vendor.entity.VendorStatus.APPROVED
            """)
    Optional<Vendor> findApprovedById(@Param("id") Long id);

    Optional<Vendor> findByUserId(Long userId);

    // Any status, for the admin application list (SMW-105); category in the same query
    @Query("select v from Vendor v join fetch v.category where v.id in :ids")
    List<Vendor> findWithCategoryByIdIn(@Param("ids") Collection<Long> ids);

    // Admin review (SMW-105). Returns 0 if the vendor isn't PENDING (e.g. SUSPENDED)
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Vendor v set v.status = :status, v.updatedAt = :now
            where v.id = :id and v.status = com.startmywedding.modules.vendor.entity.VendorStatus.PENDING
            """)
    int reviewIfPending(@Param("id") Long id, @Param("status") VendorStatus status, @Param("now") Instant now);

    // SMW-96 re-apply: category_id is updatable=false, so it only changes here and only while REJECTED.
    // Flushes before and clears after, so reload the vendor afterwards. Returns 0 if not REJECTED.
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Vendor v set v.category = :category, v.updatedAt = :now
            where v.id = :id and v.status = com.startmywedding.modules.vendor.entity.VendorStatus.REJECTED
            """)
    int changeCategoryIfRejected(@Param("id") Long id, @Param("category") VendorCategory category,
                                 @Param("now") Instant now);

    // SMW-109: locks the vendor row (select ... for update) so two package creates can't both pass the limit
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select v from Vendor v join fetch v.category where v.userId = :userId")
    Optional<Vendor> findByUserIdForUpdate(@Param("userId") Long userId);
}

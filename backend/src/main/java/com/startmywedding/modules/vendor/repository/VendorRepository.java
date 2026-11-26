package com.startmywedding.modules.vendor.repository;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.startmywedding.modules.vendor.entity.District;
import com.startmywedding.modules.vendor.entity.Vendor;

/**
 * Only the vendor module uses this.
 */
public interface VendorRepository extends JpaRepository<Vendor, Long> {

    // Public directory. A null filter means "any". Category is fetched to avoid one query per vendor.
    @Query(value = """
            select v from Vendor v join fetch v.category c
            where v.status = com.startmywedding.modules.vendor.entity.VendorStatus.APPROVED
              and (:categoryCode is null or c.code = :categoryCode)
              and (:district is null or v.district = :district)
            """,
            countQuery = """
            select count(v) from Vendor v join v.category c
            where v.status = com.startmywedding.modules.vendor.entity.VendorStatus.APPROVED
              and (:categoryCode is null or c.code = :categoryCode)
              and (:district is null or v.district = :district)
            """)
    Page<Vendor> findApproved(@Param("categoryCode") String categoryCode,
                              @Param("district") District district,
                              Pageable pageable);

    @Query("""
            select v from Vendor v join fetch v.category
            where v.id = :id and v.status = com.startmywedding.modules.vendor.entity.VendorStatus.APPROVED
            """)
    Optional<Vendor> findApprovedById(@Param("id") Long id);

    Optional<Vendor> findByUserId(Long userId);
}

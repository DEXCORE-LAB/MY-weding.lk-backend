package com.startmywedding.modules.vendor.repository;

import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.startmywedding.modules.vendor.entity.VendorApplication;
import com.startmywedding.modules.vendor.entity.VendorApplicationStatus;

/**
 * Only the vendor module uses this.
 */
public interface VendorApplicationRepository extends JpaRepository<VendorApplication, Long> {

    // A vendor's applications, newest first
    List<VendorApplication> findByVendorIdOrderBySubmittedAtDesc(Long vendorId);

    // Admin list (SMW-105)
    Page<VendorApplication> findByStatus(VendorApplicationStatus status, Pageable pageable);

    // Check and change in one statement, so two admins can't both win (SMW-105).
    // Returns 0 if it isn't PENDING any more. Clears loaded entities, so load them afterwards.
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update VendorApplication a
            set a.status = :status, a.rejectionReason = :reasons, a.rejectionNote = :note,
                a.reviewedAt = :now, a.reviewedBy = :adminId, a.updatedAt = :now
            where a.id = :id
              and a.status = com.startmywedding.modules.vendor.entity.VendorApplicationStatus.PENDING
            """)
    int reviewIfPending(@Param("id") Long id, @Param("status") VendorApplicationStatus status,
                        @Param("reasons") String reasons, @Param("note") String note,
                        @Param("adminId") Long adminId, @Param("now") Instant now);
}

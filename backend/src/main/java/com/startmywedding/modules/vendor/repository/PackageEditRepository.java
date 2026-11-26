package com.startmywedding.modules.vendor.repository;

import java.time.Instant;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.startmywedding.modules.vendor.entity.PackageEdit;

/**
 * Only the vendor module uses this.
 */
public interface PackageEditRepository extends JpaRepository<PackageEdit, Long> {

    // Edits in [from, to), e.g. from = start of this month, to = start of next month.
    @Query("""
            select count(e) from PackageEdit e
            where e.vendorPackage.id = :packageId
              and e.createdAt >= :from and e.createdAt < :to
            """)
    long countEdits(@Param("packageId") Long packageId,
                    @Param("from") Instant from,
                    @Param("to") Instant to);
}

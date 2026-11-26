package com.startmywedding.modules.vendor.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.startmywedding.modules.vendor.entity.PackageAttributeValue;

/**
 * Only the vendor module uses this.
 */
public interface PackageAttributeValueRepository extends JpaRepository<PackageAttributeValue, Long> {

    // Attribute is fetched too, so labels and units come in the same query.
    @Query("""
            select v from PackageAttributeValue v join fetch v.attribute a
            where v.vendorPackage.id in :packageIds
            order by v.vendorPackage.id, a.displayOrder
            """)
    List<PackageAttributeValue> findByPackageIds(@Param("packageIds") Collection<Long> packageIds);
}

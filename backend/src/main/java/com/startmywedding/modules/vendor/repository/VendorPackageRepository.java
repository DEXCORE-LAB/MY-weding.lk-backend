package com.startmywedding.modules.vendor.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.startmywedding.modules.vendor.entity.VendorPackage;

/**
 * Only the vendor module uses this. Soft-deleted packages are skipped by @SQLRestriction on VendorPackage.
 */
public interface VendorPackageRepository extends JpaRepository<VendorPackage, Long> {

    @Query("""
            select p from VendorPackage p
            where p.vendor.id = :vendorId
              and p.visibility = com.startmywedding.modules.vendor.entity.PackageVisibility.PUBLIC
              and p.status = com.startmywedding.modules.vendor.entity.PackageStatus.PUBLISHED
            order by p.displayOrder, p.id
            """)
    List<VendorPackage> findPublicPublishedByVendorId(@Param("vendorId") Long vendorId);

    // For the 3 / 6 limit: drafts and unpublished count, private ones don't.
    @Query("""
            select count(p) from VendorPackage p
            where p.vendor.id = :vendorId
              and p.visibility = com.startmywedding.modules.vendor.entity.PackageVisibility.PUBLIC
            """)
    long countPublicByVendorId(@Param("vendorId") Long vendorId);

    // Vendors without a public, published package are left out of the result.
    @Query("""
            select p.vendor.id as vendorId, min(p.price) as startingPrice
            from VendorPackage p
            where p.vendor.id in :vendorIds
              and p.visibility = com.startmywedding.modules.vendor.entity.PackageVisibility.PUBLIC
              and p.status = com.startmywedding.modules.vendor.entity.PackageStatus.PUBLISHED
            group by p.vendor.id
            """)
    List<VendorStartingPrice> findStartingPrices(@Param("vendorIds") Collection<Long> vendorIds);

    // Native on purpose: @SQLRestriction would hide deleted packages, and PackageLookup must see them.
    @Query(value = """
            select p.id as id,
                   v.id as vendorId,
                   v.business_name as vendorBusinessName,
                   c.code as vendorCategoryCode,
                   v.status as vendorStatus,
                   p.name as name,
                   p.price as price,
                   p.status as status,
                   p.visibility as visibility,
                   p.custom_for_couple_id as customForCoupleId,
                   case when p.deleted_at is null then 0 else 1 end as deleted
            from vendor_package p
            join vendor v on v.id = p.vendor_id
            join vendor_category c on c.id = v.category_id
            where p.id = :packageId
            """, nativeQuery = true)
    Optional<PackageLookupRow> findLookupRow(@Param("packageId") Long packageId);
}

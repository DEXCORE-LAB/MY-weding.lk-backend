package com.startmywedding.modules.vendor.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.startmywedding.modules.vendor.entity.VendorCategory;

/**
 * Only the vendor module uses this.
 */
public interface VendorCategoryRepository extends JpaRepository<VendorCategory, Long> {

    List<VendorCategory> findByActiveTrueOrderByDisplayOrderAsc();

    Optional<VendorCategory> findByCode(String code);
}

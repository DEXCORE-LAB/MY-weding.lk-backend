package com.startmywedding.modules.vendor.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.startmywedding.modules.vendor.entity.VendorPortfolioPhoto;

public interface VendorPortfolioPhotoRepository extends JpaRepository<VendorPortfolioPhoto, Long> {

    // Upload order; id breaks ties so the order never changes
    List<VendorPortfolioPhoto> findByVendorIdOrderByCreatedAtAscIdAsc(Long vendorId);

    // For the 12-photo limit (run it while the vendor row is locked)
    long countByVendorId(Long vendorId);

    // Empty for another vendor's photo, so the API answers 404
    Optional<VendorPortfolioPhoto> findByIdAndVendorId(Long id, Long vendorId);
}

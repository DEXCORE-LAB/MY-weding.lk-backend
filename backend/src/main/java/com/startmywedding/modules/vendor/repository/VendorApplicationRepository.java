package com.startmywedding.modules.vendor.repository;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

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
}

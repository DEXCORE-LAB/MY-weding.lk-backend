package com.startmywedding.modules.vendor.service;

import java.time.Instant;
import java.util.List;

import com.startmywedding.modules.vendor.entity.RejectionReason;
import com.startmywedding.modules.vendor.entity.VendorApplicationStatus;

// Result of a review for the admin module; userId is the vendor's account, reasons and note as saved
public record ReviewedApplication(Long id, Long userId, VendorApplicationStatus status, Instant reviewedAt,
        List<RejectionReason> reasons, String note) {
}

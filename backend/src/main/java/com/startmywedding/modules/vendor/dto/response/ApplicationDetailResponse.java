package com.startmywedding.modules.vendor.dto.response;

import java.time.Instant;
import java.util.List;

import com.startmywedding.modules.vendor.entity.District;
import com.startmywedding.modules.vendor.entity.RejectionReason;
import com.startmywedding.modules.vendor.entity.VendorApplicationStatus;

/**
 * Everything an admin needs to review one application (SMW-105).
 * reviewedBy is the admin's user id. previousApplications are the vendor's earlier ones, newest first.
 */
public record ApplicationDetailResponse(
        Long id,
        VendorApplicationStatus status,
        Instant submittedAt,
        boolean hasProof,
        String socialLink,
        List<RejectionReason> rejectionReasons,
        String rejectionNote,
        Instant reviewedAt,
        Long reviewedBy,
        Applicant vendor,
        List<PreviousApplicationResponse> previousApplications) {

    // The vendor's current business details, plus the account owner's name
    public record Applicant(
            Long id,
            Long userId,
            String ownerName,
            String businessName,
            CategorySummary category,
            District district,
            String description,
            String phone,
            String email) {
    }
}

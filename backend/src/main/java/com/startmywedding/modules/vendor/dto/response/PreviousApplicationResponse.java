package com.startmywedding.modules.vendor.dto.response;

import java.time.Instant;
import java.util.List;

import com.startmywedding.modules.vendor.entity.RejectionReason;
import com.startmywedding.modules.vendor.entity.VendorApplicationStatus;

// An earlier application of the same vendor (SMW-105)
public record PreviousApplicationResponse(
        Long id,
        VendorApplicationStatus status,
        Instant submittedAt,
        boolean hasProof,
        String socialLink,
        List<RejectionReason> rejectionReasons,
        String rejectionNote,
        Instant reviewedAt,
        Long reviewedBy) {
}

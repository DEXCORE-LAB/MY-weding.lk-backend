package com.startmywedding.modules.admin.event;

import java.util.List;

import com.startmywedding.modules.vendor.entity.RejectionReason;
import com.startmywedding.modules.vendor.entity.VendorApplicationStatus;

/**
 * Published by AdminVendorApplicationService after an approve or reject. The email goes out only after the commit.
 */
public record VendorApplicationReviewedEvent(Long applicationId, String email, String fullName,
        VendorApplicationStatus status, List<RejectionReason> reasons, String note) {

    // Keeps the email and the note out of any log line that prints the event
    @Override
    public String toString() {
        return "VendorApplicationReviewedEvent[applicationId=" + applicationId + ", status=" + status + "]";
    }
}

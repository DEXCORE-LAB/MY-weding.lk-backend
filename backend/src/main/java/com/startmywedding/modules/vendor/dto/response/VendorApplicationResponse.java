package com.startmywedding.modules.vendor.dto.response;

import com.startmywedding.modules.vendor.entity.VendorApplicationStatus;

// 201 answer of POST /api/v1/vendor-applications
public record VendorApplicationResponse(Long applicationId, VendorApplicationStatus status) {
}

package com.startmywedding.modules.admin.dto.response;

import java.time.Instant;

import com.startmywedding.modules.vendor.entity.VendorApplicationStatus;

// Answer of approve and reject (SMW-105)
public record ReviewResultResponse(Long id, VendorApplicationStatus status, Instant reviewedAt) {
}

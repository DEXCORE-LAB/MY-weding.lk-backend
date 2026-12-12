package com.startmywedding.modules.vendor.service;

import java.time.Instant;

import com.startmywedding.modules.vendor.entity.VendorApplicationStatus;

// Result of a review for the admin module; userId is the vendor's account
public record ReviewedApplication(Long id, Long userId, VendorApplicationStatus status, Instant reviewedAt) {
}

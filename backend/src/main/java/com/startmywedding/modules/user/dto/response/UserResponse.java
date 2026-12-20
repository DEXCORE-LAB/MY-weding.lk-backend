package com.startmywedding.modules.user.dto.response;

import java.time.Instant;

import com.startmywedding.common.security.Role;
import com.startmywedding.modules.user.entity.VendorAccountStatus;

/**
 * Public view of a user. Never contains the password hash.
 */
public record UserResponse(
        Long id,
        String email,
        Role role,
        String fullName,
        String phone,
        String status,
        boolean emailVerified,
        Instant createdAt,
        // SMW-90: null for couples and admins
        VendorAccountStatus vendorStatus,
        // SMW-94: couples only, null for older couples and everyone else
        String brideName,
        String groomName) {

    // Without couple names, for vendors and admins (and older tests)
    public UserResponse(Long id, String email, Role role, String fullName, String phone, String status,
            boolean emailVerified, Instant createdAt, VendorAccountStatus vendorStatus) {
        this(id, email, role, fullName, phone, status, emailVerified, createdAt, vendorStatus, null, null);
    }
}

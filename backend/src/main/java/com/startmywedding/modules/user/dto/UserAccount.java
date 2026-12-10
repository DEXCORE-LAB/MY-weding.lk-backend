package com.startmywedding.modules.user.dto;

import com.startmywedding.common.security.Role;
import com.startmywedding.modules.user.entity.VendorAccountStatus;

/**
 * Login data for the auth module only (has the password hash). Never return it from a controller.
 */
public record UserAccount(
        Long id,
        String email,
        String passwordHash,
        Role role,
        String fullName,
        boolean active,
        // SMW-90: null for couples and admins
        VendorAccountStatus vendorStatus) {

    // Without a vendor status, for couples and admins (and older tests)
    public UserAccount(Long id, String email, String passwordHash, Role role, String fullName, boolean active) {
        this(id, email, passwordHash, role, fullName, active, null);
    }
}

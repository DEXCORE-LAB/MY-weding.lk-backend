package com.startmywedding.modules.user.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.startmywedding.common.security.Role;
import com.startmywedding.modules.user.dto.UserAccount;
import com.startmywedding.modules.user.dto.response.UserResponse;

// Dev admin seeding with a mocked UserService. No database.
class DevAdminSeederTest {

    private static final String EMAIL = "admin@example.com";
    private static final String PASSWORD = "AdminPass1";

    private final UserService userService = mock(UserService.class);

    @Test
    void createsTheAdminAsVerified() {
        when(userService.existsByEmail(EMAIL)).thenReturn(false);
        when(userService.createUser(EMAIL, PASSWORD, "Dev Admin", null, Role.ADMIN)).thenReturn(admin(7L));

        new DevAdminSeeder(userService, EMAIL, PASSWORD).run(null);

        verify(userService).markEmailVerified(7L);
    }

    @Test
    void existingAdminGetsVerifiedWithoutBeingCreatedAgain() {
        // An admin seeded before SMW-51
        when(userService.existsByEmail(EMAIL)).thenReturn(true);
        when(userService.findAccountByEmail(EMAIL))
                .thenReturn(Optional.of(new UserAccount(7L, EMAIL, "hash", Role.ADMIN, "Dev Admin", true)));

        new DevAdminSeeder(userService, EMAIL, PASSWORD).run(null);

        verify(userService, never()).createUser(any(), any(), any(), any(), any());
        verify(userService).markEmailVerified(7L);
    }

    @Test
    void doesNothingWithoutSettings() {
        new DevAdminSeeder(userService, "", "").run(null);

        verify(userService, never()).createUser(any(), any(), any(), any(), any());
        verify(userService, never()).markEmailVerified(anyLong());
    }

    @Test
    void doesNothingWithAShortPassword() {
        new DevAdminSeeder(userService, EMAIL, "short").run(null);

        verify(userService, never()).createUser(any(), any(), any(), any(), any());
        verify(userService, never()).markEmailVerified(anyLong());
    }

    private static UserResponse admin(Long id) {
        return new UserResponse(id, EMAIL, Role.ADMIN, "Dev Admin", null, "ACTIVE", false,
                Instant.parse("2026-12-03T10:00:00Z"), null);
    }
}

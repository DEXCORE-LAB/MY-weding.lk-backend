package com.startmywedding.modules.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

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

    @Test
    void logsOnlyTheUserIdWhenCreating() {
        when(userService.existsByEmail(EMAIL)).thenReturn(false);
        when(userService.createUser(EMAIL, PASSWORD, "Dev Admin", null, Role.ADMIN)).thenReturn(admin(7L));

        List<String> lines = captureLogs(() -> new DevAdminSeeder(userService, EMAIL, PASSWORD).run(null));

        assertThat(lines).containsExactly("Created dev admin user 7");
    }

    @Test
    void logsOnlyTheUserIdWhenItAlreadyExists() {
        when(userService.existsByEmail(EMAIL)).thenReturn(true);
        when(userService.findAccountByEmail(EMAIL))
                .thenReturn(Optional.of(new UserAccount(7L, EMAIL, "hash", Role.ADMIN, "Dev Admin", true)));

        List<String> lines = captureLogs(() -> new DevAdminSeeder(userService, EMAIL, PASSWORD).run(null));

        assertThat(lines).containsExactly("Dev admin user 7 already exists");
    }

    // Runs the seeder and returns what it logged
    private static List<String> captureLogs(Runnable action) {
        Logger logger = (Logger) LoggerFactory.getLogger(DevAdminSeeder.class);
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        try {
            action.run();
        } finally {
            logger.detachAppender(logs);
        }
        return logs.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
    }

    private static UserResponse admin(Long id) {
        return new UserResponse(id, EMAIL, Role.ADMIN, "Dev Admin", null, "ACTIVE", false,
                Instant.parse("2026-12-03T10:00:00Z"), null);
    }
}

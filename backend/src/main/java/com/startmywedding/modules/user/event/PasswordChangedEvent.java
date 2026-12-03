package com.startmywedding.modules.user.event;

import java.time.Instant;

/**
 * Published by UserService.changePassword. Never carries the password or any token.
 */
public record PasswordChangedEvent(Long userId, String email, String fullName, Instant changedAt) {
}

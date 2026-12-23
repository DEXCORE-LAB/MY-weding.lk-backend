package com.startmywedding.modules.support.dto.response;

import java.time.Instant;

/**
 * One message. fromSupport = written by an admin; who it was is never sent (LP), pages show "Support team".
 */
public record SupportMessageResponse(Long id, boolean fromSupport, String message, Instant createdAt) {
}

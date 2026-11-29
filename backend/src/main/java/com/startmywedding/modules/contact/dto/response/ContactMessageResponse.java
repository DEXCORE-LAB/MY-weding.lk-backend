package com.startmywedding.modules.contact.dto.response;

import java.time.Instant;

/**
 * What the form gets back. The visitor's own text is never echoed.
 */
public record ContactMessageResponse(Long id, Instant createdAt) {
}

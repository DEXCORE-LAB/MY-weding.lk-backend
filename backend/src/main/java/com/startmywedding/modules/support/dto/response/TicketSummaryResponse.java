package com.startmywedding.modules.support.dto.response;

import java.time.Instant;

import com.startmywedding.modules.support.entity.SupportCategory;
import com.startmywedding.modules.support.entity.SupportTicketStatus;

// One row of the user's own ticket list
public record TicketSummaryResponse(
        Long id,
        SupportCategory category,
        String subject,
        SupportTicketStatus status,
        Instant createdAt,
        Instant updatedAt) {
}

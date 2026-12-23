package com.startmywedding.modules.support.dto.response;

import java.time.Instant;

import com.startmywedding.common.security.Role;
import com.startmywedding.modules.support.entity.SupportCategory;
import com.startmywedding.modules.support.entity.SupportTicketStatus;

// One row of the admin ticket list, with who opened it
public record AdminTicketSummaryResponse(
        Long id,
        String userName,
        Role userRole,
        SupportCategory category,
        String subject,
        SupportTicketStatus status,
        Instant createdAt,
        Instant updatedAt) {
}

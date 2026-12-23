package com.startmywedding.modules.support.dto.response;

import java.time.Instant;
import java.util.List;

import com.startmywedding.modules.support.entity.SupportCategory;
import com.startmywedding.modules.support.entity.SupportTicketStatus;

// The user's own ticket with its messages, oldest first
public record TicketDetailResponse(
        Long id,
        SupportCategory category,
        String subject,
        SupportTicketStatus status,
        Instant createdAt,
        Instant updatedAt,
        List<SupportMessageResponse> messages) {
}

package com.startmywedding.modules.support.dto.response;

import java.time.Instant;
import java.util.List;

import com.startmywedding.common.security.Role;
import com.startmywedding.modules.support.entity.SupportCategory;
import com.startmywedding.modules.support.entity.SupportTicketStatus;

// Any ticket for an admin, with who opened it and its messages, oldest first
public record AdminTicketDetailResponse(
        Long id,
        String userName,
        Role userRole,
        SupportCategory category,
        String subject,
        SupportTicketStatus status,
        Instant createdAt,
        Instant updatedAt,
        List<SupportMessageResponse> messages) {
}

package com.startmywedding.modules.support.mapper;

import java.util.List;

import com.startmywedding.modules.support.dto.response.AdminTicketDetailResponse;
import com.startmywedding.modules.support.dto.response.AdminTicketSummaryResponse;
import com.startmywedding.modules.support.dto.response.SupportMessageResponse;
import com.startmywedding.modules.support.dto.response.TicketDetailResponse;
import com.startmywedding.modules.support.dto.response.TicketSummaryResponse;
import com.startmywedding.modules.support.entity.SupportMessage;
import com.startmywedding.modules.support.entity.SupportTicket;
import com.startmywedding.modules.user.dto.UserSummary;

public final class SupportMapper {

    private SupportMapper() {
    }

    public static TicketSummaryResponse toSummary(SupportTicket ticket) {
        return new TicketSummaryResponse(ticket.getId(), ticket.getCategory(), ticket.getSubject(),
                ticket.getStatus(), ticket.getCreatedAt(), ticket.getUpdatedAt());
    }

    public static TicketDetailResponse toDetail(SupportTicket ticket, List<SupportMessage> messages) {
        return new TicketDetailResponse(ticket.getId(), ticket.getCategory(), ticket.getSubject(),
                ticket.getStatus(), ticket.getCreatedAt(), ticket.getUpdatedAt(), toMessages(ticket, messages));
    }

    public static AdminTicketSummaryResponse toAdminSummary(SupportTicket ticket, UserSummary user) {
        return new AdminTicketSummaryResponse(ticket.getId(), user.fullName(), user.role(), ticket.getCategory(),
                ticket.getSubject(), ticket.getStatus(), ticket.getCreatedAt(), ticket.getUpdatedAt());
    }

    public static AdminTicketDetailResponse toAdminDetail(SupportTicket ticket, UserSummary user,
            List<SupportMessage> messages) {
        return new AdminTicketDetailResponse(ticket.getId(), user.fullName(), user.role(), ticket.getCategory(),
                ticket.getSubject(), ticket.getStatus(), ticket.getCreatedAt(), ticket.getUpdatedAt(),
                toMessages(ticket, messages));
    }

    // Only the ticket's user and admins can write, so any other sender is an admin
    private static List<SupportMessageResponse> toMessages(SupportTicket ticket, List<SupportMessage> messages) {
        return messages.stream()
                .map(m -> new SupportMessageResponse(m.getId(), !m.getSenderId().equals(ticket.getUserId()),
                        m.getMessage(), m.getCreatedAt()))
                .toList();
    }
}

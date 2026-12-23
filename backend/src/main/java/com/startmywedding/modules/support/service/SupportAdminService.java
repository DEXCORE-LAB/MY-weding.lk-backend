package com.startmywedding.modules.support.service;

import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.response.PageResponse;
import com.startmywedding.modules.support.dto.response.AdminTicketDetailResponse;
import com.startmywedding.modules.support.dto.response.AdminTicketSummaryResponse;
import com.startmywedding.modules.support.entity.SupportTicket;
import com.startmywedding.modules.support.entity.SupportTicketStatus;
import com.startmywedding.modules.support.mapper.SupportMapper;
import com.startmywedding.modules.support.repository.SupportTicketRepository;
import com.startmywedding.modules.user.dto.UserSummary;
import com.startmywedding.modules.user.service.UserService;

/**
 * All tickets, for admins (SMW-138). It has no role check of its own: only call it from
 * /api/v1/admin/** endpoints. Logs have ids only.
 */
@Service
public class SupportAdminService {

    private static final Logger log = LoggerFactory.getLogger(SupportAdminService.class);

    private final SupportTicketRepository ticketRepository;
    private final SupportConversation conversation;
    private final UserService userService;

    public SupportAdminService(SupportTicketRepository ticketRepository, SupportConversation conversation,
            UserService userService) {
        this.ticketRepository = ticketRepository;
        this.conversation = conversation;
        this.userService = userService;
    }

    // A null status means all; page and size limits are checked by the controller
    @Transactional(readOnly = true)
    public PageResponse<AdminTicketSummaryResponse> list(SupportTicketStatus status, int page, int size) {
        Pageable pageable = PageRequest.of(page, size, SupportTicketService.LATEST_FIRST);
        Page<SupportTicket> tickets = status == null
                ? ticketRepository.findAll(pageable)
                : ticketRepository.findByStatus(status, pageable);

        // All users of this page in one query; the foreign key guarantees they exist
        List<Long> userIds = tickets.getContent().stream().map(SupportTicket::getUserId).distinct().toList();
        Map<Long, UserSummary> users = userIds.isEmpty() ? Map.of() : userService.findSummaries(userIds);
        return PageResponse.from(tickets.map(t -> SupportMapper.toAdminSummary(t, users.get(t.getUserId()))));
    }

    @Transactional(readOnly = true)
    public AdminTicketDetailResponse get(Long ticketId) {
        return detail(ticketRepository.findById(ticketId).orElseThrow(SupportTicketService::notFound));
    }

    @Transactional
    public AdminTicketDetailResponse reply(Long adminId, Long ticketId, String text) {
        SupportTicket ticket = lock(ticketId);
        conversation.addMessage(ticket, adminId, text, SupportTicketStatus.ANSWERED);
        log.info("Support ticket {} answered by admin {}", ticketId, adminId);
        return detail(ticket);
    }

    @Transactional
    public AdminTicketDetailResponse close(Long adminId, Long ticketId) {
        SupportTicket ticket = lock(ticketId);
        if (conversation.close(ticket)) {
            log.info("Support ticket {} closed by admin {}", ticketId, adminId);
        }
        return detail(ticket);
    }

    private SupportTicket lock(Long ticketId) {
        return ticketRepository.findWithLockById(ticketId).orElseThrow(SupportTicketService::notFound);
    }

    private AdminTicketDetailResponse detail(SupportTicket ticket) {
        UserSummary user = userService.findSummaries(List.of(ticket.getUserId())).get(ticket.getUserId());
        return SupportMapper.toAdminDetail(ticket, user, conversation.messages(ticket));
    }
}

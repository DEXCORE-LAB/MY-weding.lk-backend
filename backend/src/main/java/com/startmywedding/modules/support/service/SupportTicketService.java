package com.startmywedding.modules.support.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.startmywedding.common.exception.ResourceNotFoundException;
import com.startmywedding.common.response.PageResponse;
import com.startmywedding.modules.support.dto.request.CreateTicketRequest;
import com.startmywedding.modules.support.dto.response.TicketDetailResponse;
import com.startmywedding.modules.support.dto.response.TicketSummaryResponse;
import com.startmywedding.modules.support.entity.SupportTicket;
import com.startmywedding.modules.support.entity.SupportTicketStatus;
import com.startmywedding.modules.support.mapper.SupportMapper;
import com.startmywedding.modules.support.repository.SupportTicketRepository;

/**
 * A couple's or vendor's own tickets (SMW-138). Every lookup is scoped to the user, so another
 * user's ticket is a 404. Logs have ids only.
 */
@Service
public class SupportTicketService {

    private static final Logger log = LoggerFactory.getLogger(SupportTicketService.class);

    // Latest activity first, id breaks ties so paging is stable
    static final Sort LATEST_FIRST = Sort.by(Sort.Direction.DESC, "updatedAt", "id");

    private final SupportTicketRepository ticketRepository;
    private final SupportConversation conversation;

    public SupportTicketService(SupportTicketRepository ticketRepository, SupportConversation conversation) {
        this.ticketRepository = ticketRepository;
        this.conversation = conversation;
    }

    @Transactional
    public TicketDetailResponse create(Long userId, CreateTicketRequest request) {
        SupportTicket ticket = new SupportTicket();
        ticket.setUserId(userId);
        ticket.setCategory(request.category());
        ticket.setSubject(request.subject().strip());
        ticketRepository.save(ticket);
        conversation.saveMessage(ticket.getId(), userId, request.message());
        log.info("Support ticket {} opened by user {}", ticket.getId(), userId);
        return detail(ticket);
    }

    // Page and size limits are checked by the controller
    @Transactional(readOnly = true)
    public PageResponse<TicketSummaryResponse> list(Long userId, int page, int size) {
        return PageResponse.from(ticketRepository
                .findByUserId(userId, PageRequest.of(page, size, LATEST_FIRST))
                .map(SupportMapper::toSummary));
    }

    @Transactional(readOnly = true)
    public TicketDetailResponse get(Long userId, Long ticketId) {
        return detail(ticketRepository.findByIdAndUserId(ticketId, userId)
                .orElseThrow(SupportTicketService::notFound));
    }

    @Transactional
    public TicketDetailResponse addMessage(Long userId, Long ticketId, String text) {
        SupportTicket ticket = lockOwn(userId, ticketId);
        conversation.addMessage(ticket, userId, text, SupportTicketStatus.OPEN);
        log.info("Support ticket {}: new message from user {}", ticketId, userId);
        return detail(ticket);
    }

    @Transactional
    public TicketDetailResponse close(Long userId, Long ticketId) {
        SupportTicket ticket = lockOwn(userId, ticketId);
        if (conversation.close(ticket)) {
            log.info("Support ticket {} closed by user {}", ticketId, userId);
        }
        return detail(ticket);
    }

    private SupportTicket lockOwn(Long userId, Long ticketId) {
        return ticketRepository.findWithLockByIdAndUserId(ticketId, userId)
                .orElseThrow(SupportTicketService::notFound);
    }

    private TicketDetailResponse detail(SupportTicket ticket) {
        return SupportMapper.toDetail(ticket, conversation.messages(ticket));
    }

    static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException(SupportErrorCodes.TICKET_NOT_FOUND);
    }
}

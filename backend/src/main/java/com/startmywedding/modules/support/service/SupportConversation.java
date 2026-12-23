package com.startmywedding.modules.support.service;

import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Component;

import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.modules.support.entity.SupportMessage;
import com.startmywedding.modules.support.entity.SupportTicket;
import com.startmywedding.modules.support.entity.SupportTicketStatus;
import com.startmywedding.modules.support.repository.SupportMessageRepository;
import com.startmywedding.modules.support.repository.SupportTicketRepository;

/**
 * The message and status rules shared by the user and admin services. They load the ticket
 * (with a lock when it changes) and own the transaction.
 */
@Component
class SupportConversation {

    private final SupportTicketRepository ticketRepository;
    private final SupportMessageRepository messageRepository;

    SupportConversation(SupportTicketRepository ticketRepository, SupportMessageRepository messageRepository) {
        this.ticketRepository = ticketRepository;
        this.messageRepository = messageRepository;
    }

    List<SupportMessage> messages(SupportTicket ticket) {
        return messageRepository.findByTicketIdOrderByIdAsc(ticket.getId());
    }

    // The new status says who should answer next; 409 when closed
    void addMessage(SupportTicket ticket, Long senderId, String text, SupportTicketStatus newStatus) {
        if (ticket.getStatus() == SupportTicketStatus.CLOSED) {
            throw new DuplicateResourceException(SupportErrorCodes.TICKET_CLOSED_MESSAGE,
                    SupportErrorCodes.SUPPORT_TICKET_CLOSED);
        }
        saveMessage(ticket.getId(), senderId, text);
        ticket.setStatus(newStatus);
        // Set by hand: with an unchanged status Hibernate sees no change and keeps the old time
        ticket.setUpdatedAt(Instant.now());
        ticketRepository.saveAndFlush(ticket);
    }

    void saveMessage(Long ticketId, Long senderId, String text) {
        SupportMessage message = new SupportMessage();
        message.setTicketId(ticketId);
        message.setSenderId(senderId);
        message.setMessage(text.strip());
        messageRepository.save(message);
    }

    // Closing is final. Returns false if it was already closed (nothing changes then).
    boolean close(SupportTicket ticket) {
        if (ticket.getStatus() == SupportTicketStatus.CLOSED) {
            return false;
        }
        ticket.setStatus(SupportTicketStatus.CLOSED);
        ticketRepository.saveAndFlush(ticket);
        return true;
    }
}

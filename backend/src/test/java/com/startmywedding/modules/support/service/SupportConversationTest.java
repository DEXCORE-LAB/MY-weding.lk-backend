package com.startmywedding.modules.support.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;

import com.startmywedding.common.exception.DuplicateResourceException;
import com.startmywedding.modules.support.entity.SupportMessage;
import com.startmywedding.modules.support.entity.SupportTicket;
import com.startmywedding.modules.support.entity.SupportTicketStatus;
import com.startmywedding.modules.support.repository.SupportMessageRepository;
import com.startmywedding.modules.support.repository.SupportTicketRepository;

// The status rules, no database
class SupportConversationTest {

    private static final Instant OLD = Instant.parse("2026-12-01T10:00:00Z");

    private final SupportTicketRepository tickets = mock(SupportTicketRepository.class);
    private final SupportMessageRepository messages = mock(SupportMessageRepository.class);
    private final SupportConversation conversation = new SupportConversation(tickets, messages);

    @ParameterizedTest
    @EnumSource(value = SupportTicketStatus.class, names = { "OPEN", "ANSWERED" })
    void aMessageSetsTheNewStatusAndTheTime(SupportTicketStatus newStatus) {
        // Starts OPEN, so one case keeps the status: the time must still move
        SupportTicket ticket = ticket(SupportTicketStatus.OPEN);

        conversation.addMessage(ticket, 7L, "  Hello  ", newStatus);

        assertThat(ticket.getStatus()).isEqualTo(newStatus);
        assertThat(ticket.getUpdatedAt()).isAfter(OLD);
        ArgumentCaptor<SupportMessage> saved = ArgumentCaptor.forClass(SupportMessage.class);
        verify(messages).save(saved.capture());
        assertThat(saved.getValue().getTicketId()).isEqualTo(3L);
        assertThat(saved.getValue().getSenderId()).isEqualTo(7L);
        assertThat(saved.getValue().getMessage()).isEqualTo("Hello");
        verify(tickets).saveAndFlush(ticket);
    }

    @Test
    void aClosedTicketTakesNoMessages() {
        SupportTicket ticket = ticket(SupportTicketStatus.CLOSED);

        assertThatThrownBy(() -> conversation.addMessage(ticket, 7L, "Hello", SupportTicketStatus.OPEN))
                .isInstanceOfSatisfying(DuplicateResourceException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo("SUPPORT_TICKET_CLOSED"));

        assertThat(ticket.getStatus()).isEqualTo(SupportTicketStatus.CLOSED);
        verifyNoInteractions(tickets, messages);
    }

    @ParameterizedTest
    @EnumSource(value = SupportTicketStatus.class, names = { "OPEN", "ANSWERED" })
    void closeWorksFromAnyOtherStatus(SupportTicketStatus status) {
        SupportTicket ticket = ticket(status);

        assertThat(conversation.close(ticket)).isTrue();

        assertThat(ticket.getStatus()).isEqualTo(SupportTicketStatus.CLOSED);
        verify(tickets).saveAndFlush(any());
    }

    @Test
    void closingAgainChangesNothing() {
        SupportTicket ticket = ticket(SupportTicketStatus.CLOSED);

        assertThat(conversation.close(ticket)).isFalse();

        assertThat(ticket.getUpdatedAt()).isEqualTo(OLD);
        verifyNoInteractions(tickets);
    }

    private static SupportTicket ticket(SupportTicketStatus status) {
        SupportTicket ticket = new SupportTicket();
        ticket.setId(3L);
        ticket.setUserId(7L);
        ticket.setStatus(status);
        ticket.setUpdatedAt(OLD);
        return ticket;
    }
}

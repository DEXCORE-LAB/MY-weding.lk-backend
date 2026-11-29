package com.startmywedding.modules.contact.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataAccessResourceFailureException;

import com.startmywedding.common.email.EmailService;
import com.startmywedding.modules.contact.dto.request.ContactMessageRequest;
import com.startmywedding.modules.contact.dto.response.ContactMessageResponse;
import com.startmywedding.modules.contact.entity.ContactMessage;
import com.startmywedding.modules.contact.repository.ContactMessageRepository;

// Plain Mockito, no Spring, no database and no SMTP
@ExtendWith(OutputCaptureExtension.class)
class ContactServiceTest {

    private static final String INBOX = "team@startmywedding.local";
    // 07:15 UTC = 12:45 in Colombo (UTC+5:30)
    private static final Instant CREATED_AT = Instant.parse("2026-11-29T07:15:00Z");

    private ContactMessageRepository repository;
    private EmailService emailService;
    private ContactService service;

    @BeforeEach
    void setUp() {
        repository = mock(ContactMessageRepository.class);
        emailService = mock(EmailService.class);
        // Act like the database: give the row an id and a created time
        when(repository.save(any(ContactMessage.class))).thenAnswer(invocation -> {
            ContactMessage row = invocation.getArgument(0);
            row.setId(42L);
            row.setCreatedAt(CREATED_AT);
            return row;
        });
        service = new ContactService(repository, emailService, INBOX);
    }

    @Test
    void savesTheMessageAndReturnsIdAndCreatedAt() {
        ContactMessageResponse response = service.submit(validRequest());

        ArgumentCaptor<ContactMessage> captor = ArgumentCaptor.forClass(ContactMessage.class);
        verify(repository).save(captor.capture());
        ContactMessage saved = captor.getValue();
        assertThat(saved.getName()).isEqualTo("Nimal Perera");
        assertThat(saved.getEmail()).isEqualTo("nimal@example.com");
        assertThat(saved.getSubject()).isEqualTo("Question about packages");
        assertThat(saved.getMessage()).isEqualTo("Do you cover\nKandy weddings?");

        assertThat(response.id()).isEqualTo(42L);
        assertThat(response.createdAt()).isEqualTo(CREATED_AT);
    }

    @Test
    void savesTrimmedValues() {
        service.submit(new ContactMessageRequest("  Nimal  ", " nimal@example.com ", " Hello ", "  Do you cover Kandy?  "));

        ArgumentCaptor<ContactMessage> captor = ArgumentCaptor.forClass(ContactMessage.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getName()).isEqualTo("Nimal");
        assertThat(captor.getValue().getEmail()).isEqualTo("nimal@example.com");
        assertThat(captor.getValue().getSubject()).isEqualTo("Hello");
        assertThat(captor.getValue().getMessage()).isEqualTo("Do you cover Kandy?");
    }

    @Test
    @SuppressWarnings("unchecked")
    void emailsTheTeamInboxAfterSaving() {
        service.submit(validRequest());

        // Saved first, then the email
        InOrder order = inOrder(repository, emailService);
        order.verify(repository).save(any(ContactMessage.class));
        ArgumentCaptor<Map<String, Object>> model = ArgumentCaptor.forClass(Map.class);
        order.verify(emailService).send(eq(INBOX), eq("New contact message: Question about packages"),
                eq("contact-notification"), model.capture());

        assertThat(model.getValue()).containsExactlyInAnyOrderEntriesOf(Map.of(
                "name", "Nimal Perera",
                "email", "nimal@example.com",
                "subject", "Question about packages",
                "message", "Do you cover\nKandy weddings?",
                "receivedAt", "29 Nov 2026, 12:45 (Sri Lanka time)"));
    }

    @Test
    void requestStillSucceedsWhenSendingThrows(CapturedOutput output) {
        doThrow(new IllegalStateException("SMTP down for nimal@example.com"))
                .when(emailService).send(anyString(), anyString(), anyString(), anyMap());

        ContactMessageResponse response = service.submit(validRequest());

        assertThat(response.id()).isEqualTo(42L);
        assertThat(output).contains("Contact notification for message 42 failed: IllegalStateException");
        // Nothing the visitor typed ends up in the log, not even through the exception message
        assertThat(output).doesNotContain("nimal@example.com", "Nimal Perera", "Question about packages", "Kandy");
    }

    @Test
    void noEmailWhenSavingFails() {
        when(repository.save(any(ContactMessage.class)))
                .thenThrow(new DataAccessResourceFailureException("database down"));

        assertThatThrownBy(() -> service.submit(validRequest()))
                .isInstanceOf(DataAccessResourceFailureException.class);
        verifyNoInteractions(emailService);
    }

    private static ContactMessageRequest validRequest() {
        return new ContactMessageRequest("Nimal Perera", "nimal@example.com", "Question about packages",
                "Do you cover\nKandy weddings?");
    }
}

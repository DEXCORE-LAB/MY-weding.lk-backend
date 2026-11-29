package com.startmywedding.modules.contact.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.startmywedding.modules.contact.dto.request.ContactMessageRequest;
import com.startmywedding.modules.contact.dto.response.ContactMessageResponse;
import com.startmywedding.modules.contact.entity.ContactMessage;
import com.startmywedding.modules.contact.repository.ContactMessageRepository;

// Plain Mockito, no Spring and no database
class ContactServiceTest {

    private static final Instant CREATED_AT = Instant.parse("2026-11-29T07:15:00Z");

    private ContactMessageRepository repository;
    private ContactService service;

    @BeforeEach
    void setUp() {
        repository = mock(ContactMessageRepository.class);
        // Act like the database: give the row an id and a created time
        when(repository.save(any(ContactMessage.class))).thenAnswer(invocation -> {
            ContactMessage row = invocation.getArgument(0);
            row.setId(42L);
            row.setCreatedAt(CREATED_AT);
            return row;
        });
        service = new ContactService(repository);
    }

    @Test
    void savesTheMessageAndReturnsIdAndCreatedAt() {
        ContactMessageResponse response = service.submit(new ContactMessageRequest(
                "Nimal Perera", "nimal@example.com", "Question about packages", "Do you cover Kandy weddings?"));

        ArgumentCaptor<ContactMessage> captor = ArgumentCaptor.forClass(ContactMessage.class);
        verify(repository).save(captor.capture());
        ContactMessage saved = captor.getValue();
        assertThat(saved.getName()).isEqualTo("Nimal Perera");
        assertThat(saved.getEmail()).isEqualTo("nimal@example.com");
        assertThat(saved.getSubject()).isEqualTo("Question about packages");
        assertThat(saved.getMessage()).isEqualTo("Do you cover Kandy weddings?");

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
}

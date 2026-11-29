package com.startmywedding.modules.contact.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.startmywedding.common.config.JpaConfig;
import com.startmywedding.modules.contact.entity.ContactMessage;

import jakarta.persistence.EntityManager;

// Runs all Flyway migrations in a throwaway MySQL (skipped if Docker isn't running).
// ddl-auto=validate also runs, so a mismatch between ContactMessage and its table fails here.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(JpaConfig.class)
@Testcontainers(disabledWithoutDocker = true)
class ContactMessageRepositoryTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private ContactMessageRepository repository;

    @Test
    void savesMessageAndReadsItBack() {
        ContactMessage saved = repository.saveAndFlush(
                newMessage("Nimal Perera", "nimal@example.com", "Question about packages", "Hello,\nDo you cover Kandy?"));
        entityManager.clear();

        ContactMessage found = repository.findById(saved.getId()).orElseThrow();
        assertThat(found.getName()).isEqualTo("Nimal Perera");
        assertThat(found.getEmail()).isEqualTo("nimal@example.com");
        assertThat(found.getSubject()).isEqualTo("Question about packages");
        // Line breaks in the message are kept
        assertThat(found.getMessage()).isEqualTo("Hello,\nDo you cover Kandy?");
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(found.getUpdatedAt()).isNotNull();
    }

    @Test
    void keepsMaxLengthsAndNonAsciiText() {
        String name = "න".repeat(100);
        String email = "a".repeat(243) + "@example.com";
        String subject = "✓".repeat(150);
        String message = "m".repeat(2000);
        ContactMessage saved = repository.saveAndFlush(newMessage(name, email, subject, message));
        entityManager.clear();

        ContactMessage found = repository.findById(saved.getId()).orElseThrow();
        assertThat(found.getName()).isEqualTo(name);
        assertThat(found.getEmail()).hasSize(255).isEqualTo(email);
        assertThat(found.getSubject()).isEqualTo(subject);
        assertThat(found.getMessage()).hasSize(2000).isEqualTo(message);
    }

    @Test
    void rejectsMessageLongerThanColumn() {
        ContactMessage tooLong = newMessage("Nimal", "nimal@example.com", "Hi", "m".repeat(2001));

        assertThatThrownBy(() -> repository.saveAndFlush(tooLong))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private static ContactMessage newMessage(String name, String email, String subject, String message) {
        ContactMessage contactMessage = new ContactMessage();
        contactMessage.setName(name);
        contactMessage.setEmail(email);
        contactMessage.setSubject(subject);
        contactMessage.setMessage(message);
        return contactMessage;
    }
}

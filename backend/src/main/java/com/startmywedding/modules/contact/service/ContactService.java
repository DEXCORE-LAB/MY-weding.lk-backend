package com.startmywedding.modules.contact.service;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.startmywedding.common.email.EmailService;
import com.startmywedding.modules.contact.dto.request.ContactMessageRequest;
import com.startmywedding.modules.contact.dto.response.ContactMessageResponse;
import com.startmywedding.modules.contact.entity.ContactMessage;
import com.startmywedding.modules.contact.repository.ContactMessageRepository;

/**
 * Saves messages from the public contact form and tells the team by email.
 */
// No @Transactional here: save() commits on its own, so the email only goes out for a stored row
@Service
public class ContactService {

    static final String TEMPLATE = "contact-notification";
    static final String SUBJECT_PREFIX = "New contact message: ";

    private static final Logger log = LoggerFactory.getLogger(ContactService.class);

    // "29 Nov 2026, 13:05 (Sri Lanka time)"
    private static final DateTimeFormatter RECEIVED_AT = DateTimeFormatter
            .ofPattern("d MMM yyyy, HH:mm '(Sri Lanka time)'", Locale.ENGLISH)
            .withZone(ZoneId.of("Asia/Colombo"));

    private final ContactMessageRepository repository;
    private final EmailService emailService;
    private final String inbox;

    public ContactService(ContactMessageRepository repository, EmailService emailService,
            @Value("${app.contact.inbox}") String inbox) {
        this.repository = repository;
        this.emailService = emailService;
        this.inbox = inbox;
    }

    public ContactMessageResponse submit(ContactMessageRequest request) {
        ContactMessage contactMessage = new ContactMessage();
        contactMessage.setName(request.name());
        contactMessage.setEmail(request.email());
        contactMessage.setSubject(request.subject());
        contactMessage.setMessage(request.message());

        ContactMessage saved = repository.save(contactMessage);
        notifyTeam(saved);
        return new ContactMessageResponse(saved.getId(), saved.getCreatedAt());
    }

    // The message is already saved, so a failed email must never fail the request
    private void notifyTeam(ContactMessage saved) {
        try {
            Map<String, Object> model = Map.of(
                    "name", saved.getName(),
                    "email", saved.getEmail(),
                    "subject", saved.getSubject(),
                    "message", saved.getMessage(),
                    "receivedAt", RECEIVED_AT.format(saved.getCreatedAt()));
            emailService.send(inbox, SUBJECT_PREFIX + saved.getSubject(), TEMPLATE, model);
        } catch (Exception ex) {
            // Id and type only, never the visitor's name, email or text
            log.warn("Contact notification for message {} failed: {}", saved.getId(), ex.getClass().getSimpleName());
        }
    }
}

package com.startmywedding.modules.contact.service;

import org.springframework.stereotype.Service;

import com.startmywedding.modules.contact.dto.request.ContactMessageRequest;
import com.startmywedding.modules.contact.dto.response.ContactMessageResponse;
import com.startmywedding.modules.contact.entity.ContactMessage;
import com.startmywedding.modules.contact.repository.ContactMessageRepository;

/**
 * Saves messages from the public contact form.
 */
// No @Transactional here: save() commits on its own, so the row is stored before anything else happens
@Service
public class ContactService {

    private final ContactMessageRepository repository;

    public ContactService(ContactMessageRepository repository) {
        this.repository = repository;
    }

    public ContactMessageResponse submit(ContactMessageRequest request) {
        ContactMessage contactMessage = new ContactMessage();
        contactMessage.setName(request.name());
        contactMessage.setEmail(request.email());
        contactMessage.setSubject(request.subject());
        contactMessage.setMessage(request.message());

        ContactMessage saved = repository.save(contactMessage);
        return new ContactMessageResponse(saved.getId(), saved.getCreatedAt());
    }
}

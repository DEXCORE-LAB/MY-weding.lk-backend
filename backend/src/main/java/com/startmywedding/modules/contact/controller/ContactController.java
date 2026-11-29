package com.startmywedding.modules.contact.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.startmywedding.modules.contact.dto.request.ContactMessageRequest;
import com.startmywedding.modules.contact.dto.response.ContactMessageResponse;
import com.startmywedding.modules.contact.service.ContactService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

// Public: POST /api/v1/contact is in PublicEndpoints, no login needed
@Tag(name = "Contact", description = "Public contact form")
@RestController
@RequestMapping("/api/v1/contact")
public class ContactController {

    private final ContactService contactService;

    public ContactController(ContactService contactService) {
        this.contactService = contactService;
    }

    @Operation(summary = "Send a message to the Start My Wedding team")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ContactMessageResponse submit(@Valid @RequestBody ContactMessageRequest request) {
        return contactService.submit(request);
    }
}

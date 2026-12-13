package com.startmywedding.modules.admin.service;

import java.util.HashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.util.UriComponentsBuilder;

import com.startmywedding.common.email.EmailService;
import com.startmywedding.modules.admin.event.VendorApplicationReviewedEvent;
import com.startmywedding.modules.vendor.entity.RejectionReason;
import com.startmywedding.modules.vendor.entity.VendorApplicationStatus;

/**
 * Emails the vendor the review result (SMW-105). Runs only after the commit, so a rolled-back review sends
 * nothing. Never throws: the review is already saved, and a failed email must not show as an error to the admin.
 */
@Component
public class VendorReviewEmailListener {

    private static final Logger log = LoggerFactory.getLogger(VendorReviewEmailListener.class);

    static final String APPROVED_SUBJECT = "Your vendor application was approved";
    static final String REJECTED_SUBJECT = "Your vendor application wasn't approved";
    static final String APPROVED_TEMPLATE = "vendor-approved";
    static final String REJECTED_TEMPLATE = "vendor-rejected";

    private final EmailService emailService;
    private final String frontendUrl;

    public VendorReviewEmailListener(EmailService emailService, @Value("${app.frontend-url}") String frontendUrl) {
        this.emailService = emailService;
        this.frontendUrl = frontendUrl;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onReviewed(VendorApplicationReviewedEvent event) {
        try {
            if (event.status() == VendorApplicationStatus.APPROVED) {
                emailService.send(event.email(), APPROVED_SUBJECT, APPROVED_TEMPLATE, Map.of(
                        "fullName", event.fullName(),
                        "loginLink", link("/login")));
            } else if (event.status() == VendorApplicationStatus.REJECTED) {
                emailService.send(event.email(), REJECTED_SUBJECT, REJECTED_TEMPLATE, rejectedModel(event));
            }
        } catch (RuntimeException ex) {
            // Only the id and the error type: the message could contain the address or the note
            log.warn("Review email for vendor application {} failed: {}", event.applicationId(),
                    ex.getClass().getSimpleName());
        }
    }

    private Map<String, Object> rejectedModel(VendorApplicationReviewedEvent event) {
        // HashMap because the note may be null
        Map<String, Object> model = new HashMap<>();
        model.put("fullName", event.fullName());
        model.put("reasons", event.reasons().stream().map(RejectionReason::emailText).toList());
        model.put("note", event.note());
        model.put("reapplyLink", link("/register/vendor"));
        return model;
    }

    private String link(String path) {
        return UriComponentsBuilder.fromUriString(frontendUrl).path(path).build().toUriString();
    }
}

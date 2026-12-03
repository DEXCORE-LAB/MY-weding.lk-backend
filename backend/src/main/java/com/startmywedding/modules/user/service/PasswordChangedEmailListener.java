package com.startmywedding.modules.user.service;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.startmywedding.common.email.EmailService;
import com.startmywedding.modules.user.event.PasswordChangedEvent;

/**
 * Tells the user their password was changed, so they notice if it wasn't them.
 * Runs only after the commit: a rolled-back change sends nothing.
 */
@Component
public class PasswordChangedEmailListener {

    static final String SUBJECT = "Your Start My Wedding password was changed";
    static final String TEMPLATE = "password-changed";

    // "3 Dec 2026, 15:30 (Sri Lanka time)"
    private static final DateTimeFormatter CHANGED_AT = DateTimeFormatter
            .ofPattern("d MMM yyyy, HH:mm '(Sri Lanka time)'", Locale.ENGLISH)
            .withZone(ZoneId.of("Asia/Colombo"));

    private final EmailService emailService;
    private final String supportEmail;

    // The team inbox from the contact form is where users can reach us
    public PasswordChangedEmailListener(EmailService emailService,
            @Value("${app.contact.inbox}") String supportEmail) {
        this.emailService = emailService;
        this.supportEmail = supportEmail;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPasswordChanged(PasswordChangedEvent event) {
        // send() is async and never throws
        emailService.send(event.email(), SUBJECT, TEMPLATE, Map.of(
                "fullName", event.fullName(),
                "changedAt", CHANGED_AT.format(event.changedAt()),
                "supportEmail", supportEmail));
    }
}

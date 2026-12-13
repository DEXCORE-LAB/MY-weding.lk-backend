package com.startmywedding.modules.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import com.startmywedding.common.email.EmailService;
import com.startmywedding.modules.admin.event.VendorApplicationReviewedEvent;
import com.startmywedding.modules.vendor.entity.RejectionReason;
import com.startmywedding.modules.vendor.entity.VendorApplicationStatus;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

/**
 * The listener with real Spring event handling and a fake transaction manager (no database),
 * to prove the email only goes out after a commit and a failure never reaches the admin.
 */
class VendorReviewEmailListenerTest {

    private static final String EMAIL = "lotus.studio@example.com";
    private static final String NOTE = "Secret note for the vendor";

    private static final VendorApplicationReviewedEvent APPROVED = new VendorApplicationReviewedEvent(12L, EMAIL,
            "Nimal Perera", VendorApplicationStatus.APPROVED, List.of(), null);
    private static final VendorApplicationReviewedEvent REJECTED = new VendorApplicationReviewedEvent(12L, EMAIL,
            "Nimal Perera", VendorApplicationStatus.REJECTED,
            List.of(RejectionReason.DOCUMENT_UNCLEAR, RejectionReason.OTHER), NOTE);

    private final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(TestConfig.class);
    private final EmailService emailService = context.getBean(EmailService.class);
    private final TransactionTemplate transaction = new TransactionTemplate(
            context.getBean(PlatformTransactionManager.class));

    @AfterEach
    void close() {
        context.close();
    }

    @Test
    void approvedSendsTheLoginLinkAfterCommit() {
        transaction.executeWithoutResult(status -> context.publishEvent(APPROVED));

        verify(emailService).send(EMAIL, "Your vendor application was approved", "vendor-approved", Map.of(
                "fullName", "Nimal Perera",
                "loginLink", "http://localhost:5173/login"));
    }

    @Test
    void rejectedSendsTheReasonTextsAndTheNote() {
        transaction.executeWithoutResult(status -> context.publishEvent(REJECTED));

        verify(emailService).send(EMAIL, "Your vendor application wasn't approved", "vendor-rejected", Map.of(
                "fullName", "Nimal Perera",
                "reasons", List.of(RejectionReason.DOCUMENT_UNCLEAR.emailText(), RejectionReason.OTHER.emailText()),
                "note", NOTE,
                "reapplyLink", "http://localhost:5173/register/vendor"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void rejectedWithoutANoteStillSends() {
        VendorApplicationReviewedEvent noNote = new VendorApplicationReviewedEvent(12L, EMAIL, "Nimal Perera",
                VendorApplicationStatus.REJECTED, List.of(RejectionReason.DOCUMENT_INVALID), null);

        transaction.executeWithoutResult(status -> context.publishEvent(noNote));

        ArgumentCaptor<Map<String, Object>> model = ArgumentCaptor.forClass(Map.class);
        verify(emailService).send(eq(EMAIL), anyString(), eq("vendor-rejected"), model.capture());
        Map<String, Object> expected = new HashMap<>();
        expected.put("fullName", "Nimal Perera");
        expected.put("reasons", List.of(RejectionReason.DOCUMENT_INVALID.emailText()));
        expected.put("note", null);
        expected.put("reapplyLink", "http://localhost:5173/register/vendor");
        assertThat(model.getValue()).isEqualTo(expected);
    }

    @Test
    void sendsNothingWhenTheTransactionRollsBack() {
        transaction.executeWithoutResult(status -> {
            context.publishEvent(REJECTED);
            status.setRollbackOnly();
        });

        verifyNoInteractions(emailService);
    }

    @Test
    void aFailedEmailNeverReachesTheAdminAndLogsOnlyTheId() {
        doThrow(new IllegalStateException("mail to " + EMAIL + ": " + NOTE))
                .when(emailService).send(anyString(), anyString(), anyString(), anyMap());
        Logger logger = (Logger) LoggerFactory.getLogger(VendorReviewEmailListener.class);
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        try {
            // Without the catch, Spring would throw this out of the commit and the admin would see a 500
            assertThatCode(() -> transaction.executeWithoutResult(status -> context.publishEvent(REJECTED)))
                    .doesNotThrowAnyException();
        } finally {
            logger.detachAppender(logs);
        }

        assertThat(logs.list).singleElement().satisfies(event -> {
            assertThat(event.getFormattedMessage())
                    .isEqualTo("Review email for vendor application 12 failed: IllegalStateException");
            assertThat(event.getThrowableProxy()).isNull();
        });
    }

    @Test
    void eventToStringHidesTheEmailAndTheNote() {
        assertThat(REJECTED.toString()).contains("12", "REJECTED").doesNotContain(EMAIL, NOTE);
    }

    @Test
    void frontendUrlWithATrailingSlashGivesCleanLinks() {
        new VendorReviewEmailListener(emailService, "https://smw.example/").onReviewed(APPROVED);

        verify(emailService).send(any(), any(), any(), eq(Map.of(
                "fullName", "Nimal Perera",
                "loginLink", "https://smw.example/login")));
    }

    @Configuration
    @EnableTransactionManagement
    static class TestConfig {

        @Bean
        EmailService emailService() {
            return mock(EmailService.class);
        }

        @Bean
        VendorReviewEmailListener listener(EmailService emailService) {
            return new VendorReviewEmailListener(emailService, "http://localhost:5173");
        }

        @Bean
        PlatformTransactionManager transactionManager() {
            return new FakeTransactionManager();
        }
    }

    // Does nothing itself, but runs Spring's commit/rollback callbacks like a real one
    static class FakeTransactionManager extends AbstractPlatformTransactionManager {

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
        }
    }
}

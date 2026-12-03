package com.startmywedding.modules.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
import com.startmywedding.modules.user.event.PasswordChangedEvent;

/**
 * The listener with real Spring event handling and a fake transaction manager (no database),
 * to prove the email only goes out after a commit.
 */
class PasswordChangedEmailListenerTest {

    // 10:00 UTC = 15:30 in Sri Lanka
    private static final PasswordChangedEvent EVENT = new PasswordChangedEvent(1L, "couple@example.com",
            "Nimal Perera", Instant.parse("2026-12-03T10:00:00Z"));

    private final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(TestConfig.class);
    private final EmailService emailService = context.getBean(EmailService.class);
    private final TransactionTemplate transaction = new TransactionTemplate(
            context.getBean(PlatformTransactionManager.class));

    @AfterEach
    void close() {
        context.close();
    }

    @Test
    void sendsTheEmailAfterCommit() {
        transaction.executeWithoutResult(status -> context.publishEvent(EVENT));

        verify(emailService).send("couple@example.com", "Your Start My Wedding password was changed",
                "password-changed", Map.of(
                        "fullName", "Nimal Perera",
                        "changedAt", "3 Dec 2026, 15:30 (Sri Lanka time)",
                        "supportEmail", "contact@startmywedding.local"));
    }

    @Test
    void sendsNothingWhenTheTransactionRollsBack() {
        transaction.executeWithoutResult(status -> {
            context.publishEvent(EVENT);
            status.setRollbackOnly();
        });

        verifyNoInteractions(emailService);
    }

    @Test
    void sendsNothingWhenPublishedOutsideATransaction() {
        // changePassword is always @Transactional, so this never happens in the app
        context.publishEvent(EVENT);

        verifyNoInteractions(emailService);
    }

    @Test
    @SuppressWarnings("unchecked")
    void modelHasNoLinkOrToken() {
        new PasswordChangedEmailListener(emailService, "contact@startmywedding.local").onPasswordChanged(EVENT);

        ArgumentCaptor<Map<String, Object>> model = ArgumentCaptor.forClass(Map.class);
        verify(emailService).send(anyString(), anyString(), anyString(), model.capture());
        assertThat(model.getValue()).containsOnlyKeys("fullName", "changedAt", "supportEmail");
    }

    @Configuration
    @EnableTransactionManagement
    static class TestConfig {

        @Bean
        EmailService emailService() {
            return mock(EmailService.class);
        }

        @Bean
        PasswordChangedEmailListener listener(EmailService emailService) {
            return new PasswordChangedEmailListener(emailService, "contact@startmywedding.local");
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

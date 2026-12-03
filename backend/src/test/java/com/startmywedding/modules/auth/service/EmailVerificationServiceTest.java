package com.startmywedding.modules.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import com.startmywedding.modules.auth.config.AuthProperties;
import com.startmywedding.modules.auth.entity.EmailVerificationToken;
import com.startmywedding.modules.auth.repository.EmailVerificationTokenRepository;

/**
 * Creating verification tokens. Mocked repository, fixed clock, no database.
 */
class EmailVerificationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-03T10:00:00Z");
    private static final AuthProperties PROPERTIES = new AuthProperties(Duration.ofDays(7), false,
            Duration.ofMinutes(30), Duration.ofHours(24));

    private final EmailVerificationTokenRepository repository = mock(EmailVerificationTokenRepository.class);
    private final EmailVerificationService service = new EmailVerificationService(repository, PROPERTIES,
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void storesOnlyTheHashWith24HoursExpiry() {
        when(repository.save(any())).thenAnswer(call -> call.getArgument(0));

        String raw = service.createToken(1L);

        ArgumentCaptor<EmailVerificationToken> saved = ArgumentCaptor.forClass(EmailVerificationToken.class);
        verify(repository).save(saved.capture());
        assertThat(raw).hasSize(43);
        assertThat(saved.getValue().getUserId()).isEqualTo(1L);
        assertThat(saved.getValue().getTokenHash()).isEqualTo(TokenGenerator.sha256Hex(raw)).isNotEqualTo(raw);
        assertThat(saved.getValue().getExpiresAt()).isEqualTo(NOW.plus(Duration.ofHours(24)));
        assertThat(saved.getValue().isUsed()).isFalse();
    }

    @Test
    void closesTheUsersOlderLinksBeforeSavingTheNewOne() {
        when(repository.save(any())).thenAnswer(call -> call.getArgument(0));

        service.createToken(1L);

        // The other way round would close the new link too
        InOrder order = inOrder(repository);
        order.verify(repository).markAllUnusedAsUsed(1L, NOW);
        order.verify(repository).save(any());
    }

    @Test
    void everyTokenIsDifferent() {
        when(repository.save(any())).thenAnswer(call -> call.getArgument(0));

        assertThat(service.createToken(1L)).isNotEqualTo(service.createToken(1L));
    }
}

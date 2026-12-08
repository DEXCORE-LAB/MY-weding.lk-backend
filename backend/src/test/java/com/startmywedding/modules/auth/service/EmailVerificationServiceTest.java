package com.startmywedding.modules.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.modules.auth.config.AuthProperties;
import com.startmywedding.modules.auth.entity.EmailVerificationToken;
import com.startmywedding.modules.auth.repository.EmailVerificationTokenRepository;

/**
 * Creating and checking verification tokens. Mocked repository, fixed clock, no database.
 */
class EmailVerificationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-03T10:00:00Z");
    private static final AuthProperties PROPERTIES = new AuthProperties(Duration.ofDays(7), false,
            Duration.ofMinutes(30), Duration.ofHours(24), 5,
            Duration.ofSeconds(60), "dGVzdC1vbmx5LWVtYWlsLWNvZGUtc2VjcmV0LW5ldmVyLXVzZS1pbi1yZWFsLWFwcHMtMDEyMw==");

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
        assertThat(saved.getValue().getCodeHash()).isEqualTo(TokenGenerator.sha256Hex(raw)).isNotEqualTo(raw);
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

    // ---- consume ----

    @Test
    void validTokenReturnsUserIdAndIsUsedUp() {
        EmailVerificationToken token = stored("raw", NOW.plus(Duration.ofHours(24)), null);
        when(repository.markUsed(10L, NOW)).thenReturn(1);

        assertThat(service.consume("raw")).isEqualTo(1L);

        verify(repository).markUsed(10L, NOW);
        verify(repository).markAllUnusedAsUsed(token.getUserId(), NOW);
    }

    @Test
    void usedTokenIsRejected() {
        stored("raw", NOW.plus(Duration.ofHours(24)), NOW.minusSeconds(60));

        assertThatThrownBy(() -> service.consume("raw"))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("This verification link is invalid or has expired");
        verify(repository, never()).markUsed(anyLong(), any());
    }

    @Test
    void tokenExpiresAfter24Hours() {
        // Made exactly 24 hours ago: expired at this very moment
        stored("raw", NOW, null);

        assertThatThrownBy(() -> service.consume("raw"))
                .isInstanceOf(BadRequestException.class)
                .hasMessage(EmailVerificationService.INVALID_VERIFICATION_LINK);
    }

    @Test
    void tokenStillWorksJustBeforeExpiry() {
        stored("raw", NOW.plusSeconds(1), null);
        when(repository.markUsed(10L, NOW)).thenReturn(1);

        assertThat(service.consume("raw")).isEqualTo(1L);
    }

    @Test
    void unknownOrBlankTokenIsRejected() {
        when(repository.findByCodeHash(anyString())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.consume("nope")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.consume(" ")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.consume(null)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void lostRaceIsRejected() {
        stored("raw", NOW.plus(Duration.ofHours(24)), null);
        // Another click used it between our read and our update
        when(repository.markUsed(10L, NOW)).thenReturn(0);

        assertThatThrownBy(() -> service.consume("raw")).isInstanceOf(BadRequestException.class);
        verify(repository, never()).markAllUnusedAsUsed(anyLong(), any());
    }

    // ---- findUserId ----

    @Test
    void findUserIdAnswersEvenForUsedOrExpiredLinks() {
        stored("raw", NOW.minusSeconds(60), NOW.minusSeconds(120));

        assertThat(service.findUserId("raw")).contains(1L);
    }

    @Test
    void findUserIdIsEmptyForUnknownOrBlankTokens() {
        when(repository.findByCodeHash(anyString())).thenReturn(Optional.empty());

        assertThat(service.findUserId("nope")).isEmpty();
        assertThat(service.findUserId("")).isEmpty();
        assertThat(service.findUserId(null)).isEmpty();
    }

    // A token the repository "has" for user 1, stored under the hash of raw
    private EmailVerificationToken stored(String raw, Instant expiresAt, Instant usedAt) {
        EmailVerificationToken token = new EmailVerificationToken();
        token.setId(10L);
        token.setUserId(1L);
        token.setCodeHash(TokenGenerator.sha256Hex(raw));
        token.setExpiresAt(expiresAt);
        token.setUsedAt(usedAt);
        when(repository.findByCodeHash(TokenGenerator.sha256Hex(raw))).thenReturn(Optional.of(token));
        return token;
    }
}

package com.startmywedding.modules.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.startmywedding.common.exception.BadRequestException;
import com.startmywedding.modules.auth.config.AuthProperties;
import com.startmywedding.modules.auth.entity.PasswordResetToken;
import com.startmywedding.modules.auth.repository.PasswordResetTokenRepository;

/**
 * Expiry, single use and "newest link wins". The repository is an in-memory map, no database.
 */
class PasswordResetServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-03T10:00:00Z");
    private static final AuthProperties PROPERTIES = new AuthProperties(Duration.ofDays(7), false,
            Duration.ofMinutes(30), Duration.ofMinutes(10), 5,
            Duration.ofSeconds(60), "dGVzdC1vbmx5LWVtYWlsLWNvZGUtc2VjcmV0LW5ldmVyLXVzZS1pbi1yZWFsLWFwcHMtMDEyMw==",
            Duration.ofMinutes(60));

    private final Map<String, PasswordResetToken> tokensByHash = new HashMap<>();
    private final AtomicLong nextId = new AtomicLong(1);
    private final PasswordResetTokenRepository repository = mock(PasswordResetTokenRepository.class);

    @BeforeEach
    void fakeRepository() {
        when(repository.save(any())).thenAnswer(call -> {
            PasswordResetToken token = call.getArgument(0);
            if (token.getId() == null) {
                token.setId(nextId.getAndIncrement());
            }
            tokensByHash.put(token.getTokenHash(), token);
            return token;
        });
        when(repository.findByTokenHash(anyString()))
                .thenAnswer(call -> Optional.ofNullable(tokensByHash.get(call.getArgument(0))));
        // Same rule as the real query: only rows with used_at still empty
        when(repository.markUsed(anyLong(), any())).thenAnswer(call -> {
            Long id = call.getArgument(0);
            Instant now = call.getArgument(1);
            for (PasswordResetToken token : tokensByHash.values()) {
                if (token.getId().equals(id) && !token.isUsed()) {
                    token.setUsedAt(now);
                    return 1;
                }
            }
            return 0;
        });
        when(repository.markAllUnusedAsUsed(anyLong(), any())).thenAnswer(call -> {
            Long userId = call.getArgument(0);
            Instant now = call.getArgument(1);
            int count = 0;
            for (PasswordResetToken token : tokensByHash.values()) {
                if (token.getUserId().equals(userId) && !token.isUsed()) {
                    token.setUsedAt(now);
                    count++;
                }
            }
            return count;
        });
    }

    // ---- createToken ----

    @Test
    void createStoresOnlyTheHashWith30MinutesExpiry() {
        String raw = serviceAt(NOW).createToken(1L);

        assertThat(raw).hasSize(43);
        assertThat(tokensByHash).hasSize(1).doesNotContainKey(raw);
        PasswordResetToken stored = tokensByHash.get(TokenGenerator.sha256Hex(raw));
        assertThat(stored.getUserId()).isEqualTo(1L);
        assertThat(stored.getTokenHash()).hasSize(64).isNotEqualTo(raw);
        assertThat(stored.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(30)));
        assertThat(stored.isUsed()).isFalse();
    }

    @Test
    void newLinkClosesTheOlderOnes() {
        PasswordResetService service = serviceAt(NOW);
        String first = service.createToken(1L);
        String second = service.createToken(1L);

        assertThat(first).isNotEqualTo(second);
        assertThatThrownBy(() -> service.consume(first)).isInstanceOf(BadRequestException.class);
        assertThat(service.consume(second)).isEqualTo(1L);
    }

    @Test
    void newLinkDoesNotTouchOtherUsersLinks() {
        PasswordResetService service = serviceAt(NOW);
        String otherUsersLink = service.createToken(2L);
        service.createToken(1L);

        assertThat(service.consume(otherUsersLink)).isEqualTo(2L);
    }

    // ---- consume ----

    @Test
    void validTokenReturnsUserIdAndIsMarkedUsed() {
        String raw = serviceAt(NOW).createToken(1L);

        Long userId = serviceAt(NOW.plus(Duration.ofMinutes(29))).consume(raw);

        assertThat(userId).isEqualTo(1L);
        assertThat(tokensByHash.get(TokenGenerator.sha256Hex(raw)).getUsedAt())
                .isEqualTo(NOW.plus(Duration.ofMinutes(29)));
    }

    @Test
    void tokenWorksOnlyOnce() {
        PasswordResetService service = serviceAt(NOW);
        String raw = service.createToken(1L);
        service.consume(raw);

        assertThatThrownBy(() -> service.consume(raw))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("This reset link is invalid or has expired");
    }

    @Test
    void expiredTokenIsRejected() {
        String raw = serviceAt(NOW).createToken(1L);

        // Exactly at the expiry time counts as expired
        assertThatThrownBy(() -> serviceAt(NOW.plus(Duration.ofMinutes(30))).consume(raw))
                .isInstanceOf(BadRequestException.class)
                .hasMessage(PasswordResetService.INVALID_RESET_LINK);
        assertThat(tokensByHash.get(TokenGenerator.sha256Hex(raw)).isUsed()).isFalse();
    }

    @Test
    void unknownTokenIsRejected() {
        assertThatThrownBy(() -> serviceAt(NOW).consume("not-a-real-token"))
                .isInstanceOf(BadRequestException.class)
                .hasMessage(PasswordResetService.INVALID_RESET_LINK);
    }

    @Test
    void blankTokenIsRejected() {
        assertThatThrownBy(() -> serviceAt(NOW).consume(" "))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> serviceAt(NOW).consume(null))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void lostRaceIsRejected() {
        String raw = serviceAt(NOW).createToken(1L);
        // Another request used it between our read and our update
        when(repository.markUsed(anyLong(), any())).thenReturn(0);

        assertThatThrownBy(() -> serviceAt(NOW).consume(raw))
                .isInstanceOf(BadRequestException.class)
                .hasMessage(PasswordResetService.INVALID_RESET_LINK);
    }

    @Test
    void usingALinkClosesTheUsersOtherOpenLinks() {
        String used = serviceAt(NOW).createToken(1L);
        // A second open link for the same user, e.g. made just before
        PasswordResetToken other = new PasswordResetToken();
        other.setUserId(1L);
        other.setTokenHash("b".repeat(64));
        other.setExpiresAt(NOW.plus(Duration.ofMinutes(30)));
        repository.save(other);

        serviceAt(NOW).consume(used);

        assertThat(other.isUsed()).isTrue();
    }

    private PasswordResetService serviceAt(Instant now) {
        return new PasswordResetService(repository, PROPERTIES, Clock.fixed(now, ZoneOffset.UTC));
    }
}

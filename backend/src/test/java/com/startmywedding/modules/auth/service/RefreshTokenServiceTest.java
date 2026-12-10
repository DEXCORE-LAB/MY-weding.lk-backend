package com.startmywedding.modules.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.startmywedding.common.exception.UnauthorizedException;
import com.startmywedding.modules.auth.config.AuthProperties;
import com.startmywedding.modules.auth.entity.RefreshToken;
import com.startmywedding.modules.auth.repository.RefreshTokenRepository;

/**
 * Rotation, reuse detection and expiry. The repository is an in-memory map, no database.
 */
class RefreshTokenServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-25T10:00:00Z");
    private static final AuthProperties PROPERTIES = new AuthProperties(Duration.ofDays(7), false, Duration.ofMinutes(30),
            Duration.ofMinutes(10), 5, Duration.ofSeconds(60), "dGVzdC1vbmx5LWVtYWlsLWNvZGUtc2VjcmV0LW5ldmVyLXVzZS1pbi1yZWFsLWFwcHMtMDEyMw==",
            Duration.ofMinutes(60));

    private final Map<String, RefreshToken> tokensByHash = new HashMap<>();
    private final RefreshTokenRepository repository = mock(RefreshTokenRepository.class);
    private final RefreshTokenService service = serviceAt(NOW);

    @BeforeEach
    void fakeRepository() {
        when(repository.save(any())).thenAnswer(call -> {
            RefreshToken token = call.getArgument(0);
            tokensByHash.put(token.getTokenHash(), token);
            return token;
        });
        when(repository.findByTokenHash(anyString()))
                .thenAnswer(call -> Optional.ofNullable(tokensByHash.get(call.getArgument(0))));
        when(repository.revokeAllByUserId(anyLong(), any())).thenAnswer(call -> {
            Long userId = call.getArgument(0);
            int count = 0;
            for (RefreshToken token : tokensByHash.values()) {
                if (token.getUserId().equals(userId) && !token.isRevoked()) {
                    token.setRevoked(true);
                    count++;
                }
            }
            return count;
        });
    }

    @Test
    void createStoresOnlyTheHash() {
        String raw = service.create(1L);

        assertThat(raw).hasSizeGreaterThanOrEqualTo(43);
        assertThat(tokensByHash).doesNotContainKey(raw);
        RefreshToken stored = tokensByHash.get(RefreshTokenService.hash(raw));
        assertThat(stored.getTokenHash()).hasSize(64).isNotEqualTo(raw);
        assertThat(stored.getUserId()).isEqualTo(1L);
        assertThat(stored.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofDays(7)));
        assertThat(stored.isRevoked()).isFalse();
    }

    @Test
    void consumeReturnsUserIdAndRevokesTheToken() {
        String raw = service.create(1L);

        assertThat(service.consume(raw)).isEqualTo(1L);
        assertThat(tokensByHash.get(RefreshTokenService.hash(raw)).isRevoked()).isTrue();
    }

    @Test
    void oldTokenIsRejectedAfterRotation() {
        String oldToken = service.create(1L);
        service.consume(oldToken);
        String newToken = service.create(1L);

        assertThatThrownBy(() -> service.consume(oldToken))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid or expired refresh token");

        // Reuse detection: the stolen old token also killed the new one.
        assertThatThrownBy(() -> service.consume(newToken)).isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void reuseOnlyRevokesThatUsersTokens() {
        String userOneToken = service.create(1L);
        String userTwoToken = service.create(2L);
        service.consume(userOneToken);

        assertThatThrownBy(() -> service.consume(userOneToken)).isInstanceOf(UnauthorizedException.class);
        assertThat(service.consume(userTwoToken)).isEqualTo(2L);
    }

    @Test
    void expiredTokenIsRejected() {
        String raw = service.create(1L);
        RefreshTokenService eightDaysLater = serviceAt(NOW.plus(Duration.ofDays(8)));

        assertThatThrownBy(() -> eightDaysLater.consume(raw)).isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void unknownMissingOrBlankTokenIsRejected() {
        assertThatThrownBy(() -> service.consume("never-issued")).isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> service.consume(null)).isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> service.consume(" ")).isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void logoutRevokesTheTokenAndIgnoresUnknownOnes() {
        String raw = service.create(1L);

        service.revoke(raw);

        assertThatThrownBy(() -> service.consume(raw)).isInstanceOf(UnauthorizedException.class);
        assertThatCode(() -> service.revoke("never-issued")).doesNotThrowAnyException();
        assertThatCode(() -> service.revoke(null)).doesNotThrowAnyException();
    }

    private RefreshTokenService serviceAt(Instant instant) {
        return new RefreshTokenService(repository, PROPERTIES, Clock.fixed(instant, ZoneOffset.UTC));
    }
}

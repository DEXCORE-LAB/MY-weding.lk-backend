package com.startmywedding.modules.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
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

import com.startmywedding.modules.auth.config.AuthProperties;
import com.startmywedding.modules.auth.entity.VendorApplicationToken;
import com.startmywedding.modules.auth.repository.VendorApplicationTokenRepository;

/**
 * Vendor application tokens (SMW-90): expiry, single use, one open token per vendor.
 * The repository is an in-memory map, no database.
 */
class VendorApplicationTokenServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-09T10:00:00Z");
    private static final AuthProperties PROPERTIES = new AuthProperties(Duration.ofDays(7), false,
            Duration.ofMinutes(30), Duration.ofMinutes(10), 5, Duration.ofSeconds(60),
            EmailVerificationServiceTest.TEST_CODE_SECRET, Duration.ofMinutes(60));

    private final Map<String, VendorApplicationToken> tokensByHash = new HashMap<>();
    private final AtomicLong nextId = new AtomicLong(1);
    private final VendorApplicationTokenRepository repository = mock(VendorApplicationTokenRepository.class);

    @BeforeEach
    void fakeRepository() {
        when(repository.save(any())).thenAnswer(call -> {
            VendorApplicationToken token = call.getArgument(0);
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
            for (VendorApplicationToken token : tokensByHash.values()) {
                if (token.getId().equals(id) && !token.isUsed()) {
                    token.setUsedAt(call.getArgument(1));
                    return 1;
                }
            }
            return 0;
        });
        when(repository.markAllUnusedAsUsed(anyLong(), any())).thenAnswer(call -> {
            Long userId = call.getArgument(0);
            int count = 0;
            for (VendorApplicationToken token : tokensByHash.values()) {
                if (token.getUserId().equals(userId) && !token.isUsed()) {
                    token.setUsedAt(call.getArgument(1));
                    count++;
                }
            }
            return count;
        });
    }

    @Test
    void newTokenIsRandomAndOnlyItsHashIsStored() {
        String raw = service(NOW).createToken(2L);

        assertThat(raw).hasSize(43);
        assertThat(tokensByHash).doesNotContainKey(raw).containsKey(TokenGenerator.sha256Hex(raw));
        VendorApplicationToken saved = tokensByHash.get(TokenGenerator.sha256Hex(raw));
        assertThat(saved.getUserId()).isEqualTo(2L);
        assertThat(saved.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(60)));
        assertThat(service(NOW).createToken(2L)).isNotEqualTo(raw);
    }

    @Test
    void tokenWorksForSixtyMinutes() {
        String raw = service(NOW).createToken(2L);

        assertThat(service(NOW.plus(Duration.ofMinutes(60)).minusSeconds(1)).findOpenUserId(raw)).contains(2L);
        assertThat(service(NOW.plus(Duration.ofMinutes(60))).findOpenUserId(raw)).isEmpty();
        assertThat(service(NOW.plus(Duration.ofMinutes(60))).consume(raw)).isEmpty();
    }

    @Test
    void findOpenUserIdDoesNotUseTheToken() {
        String raw = service(NOW).createToken(2L);

        service(NOW).findOpenUserId(raw);

        assertThat(service(NOW).consume(raw)).contains(2L);
    }

    @Test
    void tokenWorksOnlyOnce() {
        String raw = service(NOW).createToken(2L);

        assertThat(service(NOW).consume(raw)).contains(2L);
        assertThat(service(NOW).consume(raw)).isEmpty();
        assertThat(service(NOW).findOpenUserId(raw)).isEmpty();
    }

    @Test
    void newestTokenWinsAndOtherVendorsAreUntouched() {
        String first = service(NOW).createToken(2L);
        String other = service(NOW).createToken(3L);
        String second = service(NOW).createToken(2L);

        assertThat(service(NOW).findOpenUserId(first)).isEmpty();
        assertThat(service(NOW).findOpenUserId(second)).contains(2L);
        assertThat(service(NOW).findOpenUserId(other)).contains(3L);
    }

    @Test
    void closeAllEndsEveryOpenTokenOfTheVendor() {
        String raw = service(NOW).createToken(2L);

        service(NOW).closeAll(2L);

        assertThat(service(NOW).findOpenUserId(raw)).isEmpty();
    }

    @Test
    void missingOrUnknownTokenIsJustEmpty() {
        assertThat(service(NOW).findOpenUserId(null)).isEmpty();
        assertThat(service(NOW).findOpenUserId("  ")).isEmpty();
        assertThat(service(NOW).findOpenUserId("not-a-real-token")).isEmpty();
        assertThat(service(NOW).consume(null)).isEmpty();
    }

    @Test
    void spacesAroundTheHeaderValueAreIgnored() {
        String raw = service(NOW).createToken(2L);

        assertThat(service(NOW).findOpenUserId(" " + raw + " ")).contains(2L);
    }

    @Test
    void expiresInIsTheConfiguredSeconds() {
        assertThat(service(NOW).expiresInSeconds()).isEqualTo(3600);
    }

    private VendorApplicationTokenService service(Instant now) {
        return new VendorApplicationTokenService(repository, PROPERTIES, Clock.fixed(now, ZoneOffset.UTC));
    }
}

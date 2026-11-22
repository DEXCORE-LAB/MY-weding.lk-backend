package com.startmywedding.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import io.jsonwebtoken.security.WeakKeyException;

class JwtServiceTest {

    // Test-only key (Base64 of a 51-byte string). Never use it outside tests.
    static final String TEST_SECRET = "dGVzdC1vbmx5LXNlY3JldC1kby1ub3QtdXNlLWluLXJlYWwtYXBwcy0wMTIzNDU2Nzg5";
    private static final String OTHER_SECRET = "YW5vdGhlci10ZXN0LW9ubHktc2VjcmV0LXRoYXQtaXMtbG9uZy1lbm91Z2g=";

    private final JwtService jwtService = service(TEST_SECRET, Duration.ofMinutes(15));

    @Test
    void createdTokenCanBeReadBack() {
        String token = jwtService.generateAccessToken(42L, "couple@example.com", Role.COUPLE);

        assertThat(jwtService.parse(token))
                .contains(new AuthenticatedUser(42L, "couple@example.com", Role.COUPLE));
    }

    @Test
    void tamperedPayloadIsRejected() {
        String coupleToken = jwtService.generateAccessToken(1L, "couple@example.com", Role.COUPLE);
        String adminToken = jwtService.generateAccessToken(1L, "couple@example.com", Role.ADMIN);

        // Swap in the ADMIN payload but keep the COUPLE signature.
        String[] couple = coupleToken.split("\\.");
        String[] admin = adminToken.split("\\.");
        String forged = couple[0] + "." + admin[1] + "." + couple[2];

        assertThat(jwtService.parse(forged)).isEmpty();
    }

    @Test
    void expiredTokenIsRejected() {
        JwtService expiringService = service(TEST_SECRET, Duration.ofMinutes(-1));
        String token = expiringService.generateAccessToken(1L, "couple@example.com", Role.COUPLE);

        assertThat(jwtService.parse(token)).isEmpty();
    }

    @Test
    void tokenSignedWithAnotherSecretIsRejected() {
        String token = service(OTHER_SECRET, Duration.ofMinutes(15))
                .generateAccessToken(1L, "couple@example.com", Role.ADMIN);

        assertThat(jwtService.parse(token)).isEmpty();
    }

    @Test
    void garbageIsRejected() {
        assertThat(jwtService.parse("not-a-jwt")).isEmpty();
        assertThat(jwtService.parse("")).isEmpty();
    }

    @Test
    void missingSecretFailsAtStartup() {
        assertThatThrownBy(() -> service("", Duration.ofMinutes(15)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shortSecretFailsAtStartup() {
        // "short-secret" in Base64, only 12 bytes.
        assertThatThrownBy(() -> service("c2hvcnQtc2VjcmV0", Duration.ofMinutes(15)))
                .isInstanceOf(WeakKeyException.class);
    }

    private static JwtService service(String secret, Duration expiration) {
        return new JwtService(new JwtProperties(secret, expiration));
    }
}

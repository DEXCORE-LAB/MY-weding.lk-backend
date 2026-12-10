package com.startmywedding.modules.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

class VerificationCodeHasherTest {

    // Test-only keys, never use them outside tests
    private static final String SECRET = base64("test-only-email-code-secret-never-use-in-real-apps-0123");
    private static final String OTHER_SECRET = base64("another-test-only-email-code-secret-for-tests-9876");

    private final VerificationCodeHasher hasher = new VerificationCodeHasher(SECRET);

    @Test
    void codesAreAlwaysSixDigits() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 2_000; i++) {
            String code = hasher.newCode();
            assertThat(code).matches("[0-9]{6}");
            seen.add(code);
        }
        // Random, not the same code over and over
        assertThat(seen.size()).isGreaterThan(1_900);
    }

    @Test
    void leadingZerosAreKept() {
        assertThat(VerificationCodeHasher.format(42_913)).isEqualTo("042913");
        assertThat(VerificationCodeHasher.format(0)).isEqualTo("000000");
        assertThat(VerificationCodeHasher.format(999_999)).isEqualTo("999999");
    }

    @Test
    void hashIs64HexCharactersAndNeverTheCode() {
        String hash = hasher.hash(1L, "042913");

        assertThat(hash).hasSize(64).matches("[0-9a-f]{64}").doesNotContain("042913");
        // Not a plain SHA-256, which anyone could brute-force from a DB leak
        assertThat(hash).isNotEqualTo(TokenGenerator.sha256Hex("042913"))
                .isNotEqualTo(TokenGenerator.sha256Hex("1:042913"));
    }

    @Test
    void sameInputGivesSameHash() {
        assertThat(hasher.hash(1L, "042913")).isEqualTo(new VerificationCodeHasher(SECRET).hash(1L, "042913"));
    }

    @Test
    void sameCodeGivesADifferentHashPerUser() {
        assertThat(hasher.hash(1L, "042913")).isNotEqualTo(hasher.hash(2L, "042913"));
    }

    @Test
    void anotherSecretGivesAnotherHash() {
        assertThat(hasher.hash(1L, "042913"))
                .isNotEqualTo(new VerificationCodeHasher(OTHER_SECRET).hash(1L, "042913"));
    }

    @Test
    void matchesOnlyTheRightCodeForTheRightUser() {
        String stored = hasher.hash(1L, "042913");

        assertThat(hasher.matches(1L, "042913", stored)).isTrue();
        assertThat(hasher.matches(1L, "042914", stored)).isFalse();
        // Someone else's code row doesn't work for this user
        assertThat(hasher.matches(2L, "042913", stored)).isFalse();
        assertThat(hasher.matches(1L, null, stored)).isFalse();
        assertThat(hasher.matches(1L, "042913", null)).isFalse();
    }

    @Test
    void missingSecretStopsStartup() {
        assertThatThrownBy(() -> new VerificationCodeHasher(null)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new VerificationCodeHasher("  ")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void nonBase64SecretStopsStartupWithoutShowingIt() {
        String notBase64 = "not base64 at all %%%";

        assertThatThrownBy(() -> new VerificationCodeHasher(notBase64))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Base64")
                .hasMessageNotContaining(notBase64);
    }

    @Test
    void shortSecretStopsStartup() {
        String thirtyOneBytes = base64("x".repeat(31));

        assertThatThrownBy(() -> new VerificationCodeHasher(thirtyOneBytes))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("at least 32 bytes")
                .hasMessageNotContaining(thirtyOneBytes);
        // Exactly 32 is fine
        new VerificationCodeHasher(base64("x".repeat(32)));
    }

    @Test
    void spacesAroundTheSecretAreIgnored() {
        assertThat(new VerificationCodeHasher(" " + SECRET + " ").hash(1L, "042913"))
                .isEqualTo(hasher.hash(1L, "042913"));
    }

    private static String base64(String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }
}

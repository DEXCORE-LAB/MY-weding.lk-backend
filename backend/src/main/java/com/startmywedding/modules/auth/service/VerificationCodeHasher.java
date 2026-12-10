package com.startmywedding.modules.auth.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Makes 6-digit email codes and their HMAC-SHA256 hash for the database (SMW-89).
 * A plain SHA-256 of a 6-digit code can be brute-forced in milliseconds from a DB leak;
 * with HMAC the attacker also needs the secret, which isn't in the database.
 * Never log the code or the secret.
 */
final class VerificationCodeHasher {

    static final int MIN_SECRET_BYTES = 32;
    private static final String ALGORITHM = "HmacSHA256";
    private static final int CODE_RANGE = 1_000_000;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final SecretKeySpec key;

    // Fails at startup if the secret is missing or weak; the message never contains the secret
    VerificationCodeHasher(String base64Secret) {
        if (base64Secret == null || base64Secret.isBlank()) {
            throw new IllegalStateException("EMAIL_VERIFICATION_CODE_SECRET is not set");
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(base64Secret.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("EMAIL_VERIFICATION_CODE_SECRET is not valid Base64");
        }
        if (bytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "EMAIL_VERIFICATION_CODE_SECRET must be at least " + MIN_SECRET_BYTES + " bytes");
        }
        this.key = new SecretKeySpec(bytes, ALGORITHM);
    }

    // 000000 to 999999, leading zeros kept
    String newCode() {
        return format(SECURE_RANDOM.nextInt(CODE_RANGE));
    }

    static String format(int number) {
        return String.format("%06d", number);
    }

    // The user id is mixed in, so the same code gives a different hash for every user
    String hash(Long userId, String code) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            byte[] digest = mac.doFinal((userId + ":" + code).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (GeneralSecurityException ex) {
            // Every Java runtime has HmacSHA256
            throw new IllegalStateException(ex);
        }
    }

    // Constant-time compare, so response time doesn't show how close a guess was
    boolean matches(Long userId, String code, String storedHash) {
        if (code == null || storedHash == null) {
            return false;
        }
        byte[] expected = storedHash.getBytes(StandardCharsets.US_ASCII);
        byte[] actual = hash(userId, code).getBytes(StandardCharsets.US_ASCII);
        return MessageDigest.isEqual(expected, actual);
    }
}

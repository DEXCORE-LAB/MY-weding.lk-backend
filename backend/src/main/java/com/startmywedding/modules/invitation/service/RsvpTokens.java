package com.startmywedding.modules.invitation.service;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.regex.Pattern;

/**
 * RSVP link tokens: 32 random bytes, URL-safe Base64 without padding (43 characters), like auth's TokenGenerator.
 */
final class RsvpTokens {

    private static final int TOKEN_BYTES = 32;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Pattern SHAPE = Pattern.compile("^[A-Za-z0-9_-]{43}$");

    private RsvpTokens() {
    }

    static String newToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    // Lets the public API reject junk without a database lookup
    static boolean hasValidShape(String token) {
        return token != null && SHAPE.matcher(token).matches();
    }
}

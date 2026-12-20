package com.startmywedding.modules.auth.validation;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Sri Lankan mobile numbers (SMW-94). Accepts "+94 77 123 4567", "+94771234567", "0771234567",
 * "771234567", with spaces or hyphens anywhere. Stored as "+94" + 9 digits, e.g. +94771234567.
 * Mobile only: the 9 digits start with 7.
 */
public final class SriLankanPhoneNumbers {

    // After removing spaces and hyphens: optional +94 or 0, then 7 and 8 more digits
    private static final Pattern MOBILE = Pattern.compile("^(?:\\+94|0)?(7[0-9]{8})$");

    private SriLankanPhoneNumbers() {
    }

    // Empty if it isn't a Sri Lankan mobile number (or is null)
    public static Optional<String> normalise(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        Matcher matcher = MOBILE.matcher(raw.replaceAll("[ -]", ""));
        if (!matcher.matches()) {
            return Optional.empty();
        }
        return Optional.of("+94" + matcher.group(1));
    }

    public static boolean isValid(String raw) {
        return normalise(raw).isPresent();
    }
}

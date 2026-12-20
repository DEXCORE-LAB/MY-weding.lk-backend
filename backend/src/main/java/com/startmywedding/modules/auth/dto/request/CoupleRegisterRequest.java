package com.startmywedding.modules.auth.dto.request;

import com.startmywedding.common.validation.MaxUtf8Bytes;
import com.startmywedding.modules.auth.validation.SriLankanPhone;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Couple sign-up (SMW-94). Confirm-password is checked by the frontend only.
 * Names are trimmed before validation, so the 60-character limit counts the real name.
 */
public record CoupleRegisterRequest(
        @NotBlank @Email @Size(max = 255)
        String email,

        @NotBlank
        @Size(min = 8, max = 72)
        // BCrypt limit: 72 bytes, not characters
        @MaxUtf8Bytes(72)
        @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).+$", message = "must contain at least one letter and one number")
        String password,

        @NotBlank @Size(max = 60)
        String brideName,

        @NotBlank @Size(max = 60)
        String groomName,

        // Required; stored as +947XXXXXXXX by AuthService
        @NotBlank @SriLankanPhone
        String phone,

        // Boolean, not boolean, so a missing value is an error instead of false
        @NotNull(message = "must be accepted") @AssertTrue(message = "must be accepted")
        Boolean acceptedTerms) {

    public CoupleRegisterRequest {
        brideName = strip(brideName);
        groomName = strip(groomName);
    }

    private static String strip(String value) {
        return value == null ? null : value.strip();
    }
}

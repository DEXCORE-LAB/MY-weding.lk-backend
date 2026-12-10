package com.startmywedding.modules.auth.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * The email the code was sent to, and the 6-digit code from that email (SMW-89).
 */
public record VerifyEmailRequest(
        @NotBlank @Email @Size(max = 255)
        String email,

        // [0-9], not \d: only ASCII digits. Leading zeros are part of the code, so it's a String.
        @NotNull @Pattern(regexp = "[0-9]{6}", message = "must be exactly 6 digits")
        String code) {
}

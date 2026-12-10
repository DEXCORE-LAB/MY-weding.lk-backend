package com.startmywedding.modules.auth.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Who wants a new verification code (SMW-89). Public, so it's the email, not a login.
 */
public record ResendVerificationRequest(
        @NotBlank @Email @Size(max = 255)
        String email) {
}

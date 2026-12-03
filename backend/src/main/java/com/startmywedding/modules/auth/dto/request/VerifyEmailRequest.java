package com.startmywedding.modules.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * token comes from the link in the verification email.
 */
public record VerifyEmailRequest(
        // Our tokens are 43 characters; the cap just stops huge junk values
        @NotBlank @Size(max = 100)
        String token) {
}

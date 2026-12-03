package com.startmywedding.modules.auth.dto.request;

import com.startmywedding.common.validation.MaxUtf8Bytes;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * token comes from the email link. newPassword has the same rules as registration.
 */
public record ResetPasswordRequest(
        // Our tokens are 43 characters; the cap just stops huge junk values
        @NotBlank @Size(max = 100)
        String token,

        @NotBlank
        @Size(min = 8, max = 72)
        @MaxUtf8Bytes(72)
        @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).+$", message = "must contain at least one letter and one number")
        String newPassword) {
}

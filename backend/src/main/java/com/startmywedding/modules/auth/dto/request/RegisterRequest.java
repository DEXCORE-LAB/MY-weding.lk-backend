package com.startmywedding.modules.auth.dto.request;

import com.startmywedding.common.validation.MaxUtf8Bytes;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Same body for couples and vendors. The role comes from the URL, never from the client.
 */
public record RegisterRequest(
        @NotBlank @Email @Size(max = 255)
        String email,

        @NotBlank
        @Size(min = 8, max = 72)
        // BCrypt limit: 72 bytes, not characters (é is 2 bytes, an emoji 4)
        @MaxUtf8Bytes(72)
        @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).+$", message = "must contain at least one letter and one number")
        String password,

        @NotBlank @Size(max = 100)
        String fullName,

        // Optional. Digits with an optional leading +, e.g. +94771234567.
        @Pattern(regexp = "^\\+?[0-9]{9,15}$", message = "must be 9 to 15 digits, optionally starting with +")
        String phone) {
}

package com.startmywedding.modules.contact.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Body of the public contact form. Every value is trimmed first, so the rules check the trimmed text.
 */
public record ContactMessageRequest(
        @NotBlank @Size(max = 100)
        String name,

        @NotBlank @Email @Size(max = 255)
        String email,

        // The subject goes into an email header, so no line breaks (header injection)
        @NotBlank @Size(max = 150)
        @Pattern(regexp = "[^\\r\\n]*", message = "must not contain line breaks")
        String subject,

        @NotBlank @Size(min = 10, max = 2000)
        String message) {

    // Runs whenever the record is built, also when Jackson reads the JSON
    public ContactMessageRequest {
        name = strip(name);
        email = strip(email);
        subject = strip(subject);
        message = strip(message);
    }

    // null stays null so @NotBlank reports it
    private static String strip(String value) {
        return value == null ? null : value.strip();
    }
}

package com.startmywedding.common.response;

import java.time.Instant;
import java.util.List;

import org.springframework.http.HttpStatus;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * The one error format for the whole API. fieldErrors is only sent for validation errors.
 * code is an optional machine-readable reason the frontend can react to (e.g. VENDOR_PENDING_REVIEW);
 * left out of the JSON when there is none.
 */
public record ErrorResponse(
        Instant timestamp,
        int status,
        String error,
        String message,
        String path,
        @JsonInclude(JsonInclude.Include.NON_NULL) List<FieldError> fieldErrors,
        @JsonInclude(JsonInclude.Include.NON_NULL) String code) {

    // One invalid input field, e.g. {"field": "email", "message": "must not be blank"}.
    public record FieldError(String field, String message) {
    }

    public static ErrorResponse of(HttpStatus status, String message, String path) {
        return of(status, message, path, null);
    }

    public static ErrorResponse of(HttpStatus status, String message, String path, List<FieldError> fieldErrors) {
        // Keep null instead of an empty list so the key is left out of the JSON.
        List<FieldError> errors = (fieldErrors == null || fieldErrors.isEmpty()) ? null : List.copyOf(fieldErrors);
        return new ErrorResponse(Instant.now(), status.value(), status.getReasonPhrase(), message, path, errors, null);
    }

    // With a machine-readable code; null means no code in the JSON
    public static ErrorResponse withCode(HttpStatus status, String message, String path, String code) {
        return new ErrorResponse(Instant.now(), status.value(), status.getReasonPhrase(), message, path, null, code);
    }
}

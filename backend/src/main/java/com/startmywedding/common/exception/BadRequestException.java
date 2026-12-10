package com.startmywedding.common.exception;

// Business-rule errors that should return 400, e.g. "Advance can only be paid 30 to 14 days before the wedding".
// An optional code goes into ErrorResponse.code so the frontend doesn't match on the message.
public class BadRequestException extends RuntimeException {

    private final String code;

    public BadRequestException(String message) {
        this(message, null);
    }

    public BadRequestException(String message, String code) {
        super(message);
        this.code = code;
    }

    // null when there is no code
    public String getCode() {
        return code;
    }
}

package com.startmywedding.common.exception;

// Business-rule errors that should return 400, e.g. "Advance can only be paid 30 to 14 days before the wedding".
public class BadRequestException extends RuntimeException {

    public BadRequestException(String message) {
        super(message);
    }
}

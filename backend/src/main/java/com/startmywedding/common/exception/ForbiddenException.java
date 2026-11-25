package com.startmywedding.common.exception;

// 403 with our own message, e.g. "Account is disabled".
public class ForbiddenException extends RuntimeException {

    public ForbiddenException(String message) {
        super(message);
    }
}

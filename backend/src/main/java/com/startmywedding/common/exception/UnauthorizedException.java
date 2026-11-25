package com.startmywedding.common.exception;

// 401 with our own message, e.g. "Invalid email or password" or a bad refresh token.
public class UnauthorizedException extends RuntimeException {

    public UnauthorizedException(String message) {
        super(message);
    }
}

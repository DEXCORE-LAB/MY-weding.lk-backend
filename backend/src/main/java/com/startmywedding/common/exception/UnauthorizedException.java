package com.startmywedding.common.exception;

// 401 with our own message, e.g. "Invalid email or password" or a bad refresh token.
// An optional code goes into ErrorResponse.code (e.g. APPLICATION_TOKEN_INVALID).
public class UnauthorizedException extends RuntimeException {

    private final String code;

    public UnauthorizedException(String message) {
        this(message, null);
    }

    public UnauthorizedException(String message, String code) {
        super(message);
        this.code = code;
    }

    // null when there is no code
    public String getCode() {
        return code;
    }
}

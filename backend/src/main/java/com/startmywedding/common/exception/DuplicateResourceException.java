package com.startmywedding.common.exception;

// 409. An optional code goes into ErrorResponse.code.
public class DuplicateResourceException extends RuntimeException {

    private final String code;

    public DuplicateResourceException(String message) {
        this(message, null);
    }

    public DuplicateResourceException(String message, String code) {
        super(message);
        this.code = code;
    }

    // null when there is no code
    public String getCode() {
        return code;
    }
}

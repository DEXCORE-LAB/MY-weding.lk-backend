package com.startmywedding.common.exception;

// 403 with our own message, e.g. "Account is disabled".
// An optional code goes into ErrorResponse.code so the frontend can react (e.g. VENDOR_REJECTED).
public class ForbiddenException extends RuntimeException {

    private final String code;

    public ForbiddenException(String message) {
        this(message, null);
    }

    public ForbiddenException(String message, String code) {
        super(message);
        this.code = code;
    }

    // null when there is no code
    public String getCode() {
        return code;
    }
}

package com.startmywedding.common.exception;

// 429: the client must wait, e.g. "Please wait 42 seconds before requesting a new code".
// The handler also sends retryAfterSeconds as the Retry-After header. Reused by rate limiting (SMW-106).
// An optional code goes into ErrorResponse.code.
public class TooManyRequestsException extends RuntimeException {

    private final long retryAfterSeconds;
    private final String code;

    public TooManyRequestsException(String message, long retryAfterSeconds) {
        this(message, retryAfterSeconds, null);
    }

    public TooManyRequestsException(String message, long retryAfterSeconds, String code) {
        super(message);
        this.retryAfterSeconds = retryAfterSeconds;
        this.code = code;
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }

    // null when there is no code
    public String getCode() {
        return code;
    }
}

package com.startmywedding.common.exception;

// 429: the client must wait, e.g. "Please wait 42 seconds before requesting a new code".
// The handler also sends retryAfterSeconds as the Retry-After header. Reused by rate limiting (SMW-106).
public class TooManyRequestsException extends RuntimeException {

    private final long retryAfterSeconds;

    public TooManyRequestsException(String message, long retryAfterSeconds) {
        super(message);
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}

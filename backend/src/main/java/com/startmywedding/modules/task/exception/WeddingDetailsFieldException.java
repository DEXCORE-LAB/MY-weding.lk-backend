package com.startmywedding.modules.task.exception;

/**
 * A wedding details field the service rejected (past date, unknown district).
 * WeddingDetailsExceptionHandler turns it into the normal 400 "Validation failed" with one fieldError.
 */
public class WeddingDetailsFieldException extends RuntimeException {

    private final String field;

    public WeddingDetailsFieldException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String getField() {
        return field;
    }
}

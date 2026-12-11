package com.startmywedding.common.exception;

// Thrown by a caller's own size check; GlobalExceptionHandler answers 413 FILE_TOO_LARGE
public class FileTooLargeException extends RuntimeException {

    public FileTooLargeException(String message) {
        super(message);
    }
}

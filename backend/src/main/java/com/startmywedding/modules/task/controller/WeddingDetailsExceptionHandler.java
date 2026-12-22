package com.startmywedding.modules.task.controller;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.startmywedding.common.response.ErrorResponse;
import com.startmywedding.common.response.ErrorResponse.FieldError;
import com.startmywedding.modules.task.exception.WeddingDetailsFieldException;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Only for WeddingDetailsController. Same JSON as a Bean Validation error, so the frontend handles both alike.
 * Runs before GlobalExceptionHandler, whose catch-all would otherwise turn this into a 500.
 */
@RestControllerAdvice(assignableTypes = WeddingDetailsController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
public class WeddingDetailsExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(WeddingDetailsExceptionHandler.class);

    @ExceptionHandler(WeddingDetailsFieldException.class)
    public ResponseEntity<ErrorResponse> handleFieldError(WeddingDetailsFieldException ex, HttpServletRequest request) {
        log.debug("Wedding details rejected: {}", ex.getField());
        ErrorResponse body = ErrorResponse.of(HttpStatus.BAD_REQUEST, "Validation failed", request.getRequestURI(),
                List.of(new FieldError(ex.getField(), ex.getMessage())));
        return ResponseEntity.badRequest().body(body);
    }
}

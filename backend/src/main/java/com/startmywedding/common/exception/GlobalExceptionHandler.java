package com.startmywedding.common.exception;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import com.startmywedding.common.response.ErrorResponse;
import com.startmywedding.common.response.ErrorResponse.FieldError;
import com.startmywedding.common.security.SecurityErrorHandler;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;

/**
 * Turns exceptions thrown by controllers and services into ErrorResponse JSON.
 * Security errors from filters (no/invalid token, wrong role) are handled by SecurityErrorHandler.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private static final String VALIDATION_FAILED = "Validation failed";

    // 413 code for every upload size limit
    public static final String FILE_TOO_LARGE = "FILE_TOO_LARGE";

    // The RSVP token is a secret in the path (SMW-113): logs show /api/v1/rsvp/*** instead
    private static final Pattern RSVP_TOKEN = Pattern.compile("^(/api/v1/rsvp/)[^/]+");

    // ---- Our own exceptions ----

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(ResourceNotFoundException ex, HttpServletRequest request) {
        return build(HttpStatus.NOT_FOUND, ex.getMessage(), request);
    }

    @ExceptionHandler(DuplicateResourceException.class)
    public ResponseEntity<ErrorResponse> handleDuplicate(DuplicateResourceException ex, HttpServletRequest request) {
        return withCode(HttpStatus.CONFLICT, ex.getMessage(), request, ex.getCode());
    }

    @ExceptionHandler(BadRequestException.class)
    public ResponseEntity<ErrorResponse> handleBadRequest(BadRequestException ex, HttpServletRequest request) {
        return withCode(HttpStatus.BAD_REQUEST, ex.getMessage(), request, ex.getCode());
    }

    // 429 + Retry-After (seconds). CorsConfig exposes the header so the frontend can read it.
    @ExceptionHandler(TooManyRequestsException.class)
    public ResponseEntity<ErrorResponse> handleTooManyRequests(TooManyRequestsException ex,
            HttpServletRequest request) {
        log.debug("Too many requests on {}", logPath(request));
        HttpStatus status = HttpStatus.TOO_MANY_REQUESTS;
        return ResponseEntity.status(status)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()))
                .body(ErrorResponse.withCode(status, ex.getMessage(), request.getRequestURI(), ex.getCode()));
    }

    @ExceptionHandler(UnauthorizedException.class)
    public ResponseEntity<ErrorResponse> handleUnauthorized(UnauthorizedException ex, HttpServletRequest request) {
        log.debug("Unauthorized on {}: {}", logPath(request), ex.getMessage());
        return withCode(HttpStatus.UNAUTHORIZED, ex.getMessage(), request, ex.getCode());
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<ErrorResponse> handleForbidden(ForbiddenException ex, HttpServletRequest request) {
        log.debug("Forbidden on {}: {}", logPath(request), ex.getMessage());
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ErrorResponse.withCode(HttpStatus.FORBIDDEN, ex.getMessage(), request.getRequestURI(),
                        ex.getCode()));
    }

    // ---- Validation ----

    // @Valid @RequestBody failed.
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleBodyValidation(MethodArgumentNotValidException ex,
            HttpServletRequest request) {
        List<FieldError> fieldErrors = new ArrayList<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(error -> fieldErrors.add(new FieldError(error.getField(), error.getDefaultMessage())));
        // Class-level rules (e.g. "passwords must match") have no single field.
        ex.getBindingResult().getGlobalErrors()
                .forEach(error -> fieldErrors.add(new FieldError(error.getObjectName(), error.getDefaultMessage())));
        log.debug("Validation failed on {}: {} error(s)", logPath(request), fieldErrors.size());
        return build(HttpStatus.BAD_REQUEST, VALIDATION_FAILED, request, fieldErrors);
    }

    // Constraints directly on controller parameters, e.g. @RequestParam @Min(1) int page.
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ErrorResponse> handleMethodValidation(HandlerMethodValidationException ex,
            HttpServletRequest request) {
        List<FieldError> fieldErrors = new ArrayList<>();
        ex.getParameterValidationResults().forEach(result -> {
            if (result instanceof ParameterErrors errors) {
                errors.getFieldErrors()
                        .forEach(error -> fieldErrors.add(new FieldError(error.getField(), error.getDefaultMessage())));
            } else {
                String name = result.getMethodParameter().getParameterName();
                result.getResolvableErrors()
                        .forEach(error -> fieldErrors.add(new FieldError(name, error.getDefaultMessage())));
            }
        });
        log.debug("Parameter validation failed on {}", logPath(request));
        return build(HttpStatus.BAD_REQUEST, VALIDATION_FAILED, request, fieldErrors);
    }

    // @Validated on a service or component.
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ErrorResponse> handleConstraintViolation(ConstraintViolationException ex,
            HttpServletRequest request) {
        List<FieldError> fieldErrors = ex.getConstraintViolations().stream()
                .map(violation -> new FieldError(lastNodeName(violation.getPropertyPath()), violation.getMessage()))
                .toList();
        log.debug("Constraint violation on {}", logPath(request));
        return build(HttpStatus.BAD_REQUEST, VALIDATION_FAILED, request, fieldErrors);
    }

    // ---- Bad requests from Spring MVC ----

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleNotReadable(HttpMessageNotReadableException ex,
            HttpServletRequest request) {
        log.debug("Malformed request body on {}", logPath(request));
        return build(HttpStatus.BAD_REQUEST, "Malformed request body", request);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex,
            HttpServletRequest request) {
        log.debug("Type mismatch for '{}' on {}", ex.getName(), logPath(request));
        return build(HttpStatus.BAD_REQUEST, "Invalid value for parameter '" + ex.getName() + "'", request);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> handleMissingParameter(MissingServletRequestParameterException ex,
            HttpServletRequest request) {
        log.debug("Missing parameter '{}' on {}", ex.getParameterName(), logPath(request));
        return build(HttpStatus.BAD_REQUEST, "Missing required parameter '" + ex.getParameterName() + "'", request);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex,
            HttpServletRequest request) {
        log.debug("Method {} not supported on {}", ex.getMethod(), logPath(request));
        HttpStatus status = HttpStatus.METHOD_NOT_ALLOWED;
        ErrorResponse body = ErrorResponse.of(status, "HTTP method " + ex.getMethod() + " is not supported for this path",
                request.getRequestURI());
        // Tell the client which methods do work here.
        Set<HttpMethod> allowed = ex.getSupportedHttpMethods();
        HttpHeaders headers = new HttpHeaders();
        if (allowed != null && !allowed.isEmpty()) {
            headers.setAllow(allowed);
        }
        return ResponseEntity.status(status).headers(headers).body(body);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex,
            HttpServletRequest request) {
        log.debug("Unsupported content type {} on {}", ex.getContentType(), logPath(request));
        return build(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Content type is not supported", request);
    }

    // No controller matches the URL.
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoResource(NoResourceFoundException ex, HttpServletRequest request) {
        log.debug("No endpoint for {} {}", request.getMethod(), logPath(request));
        return build(HttpStatus.NOT_FOUND, "Resource not found", request);
    }

    // ---- File uploads ----

    // 413 for too-large uploads and FileTooLargeException
    @ExceptionHandler({ MaxUploadSizeExceededException.class, FileTooLargeException.class })
    public ResponseEntity<ErrorResponse> handleMaxUploadSize(Exception ex, HttpServletRequest request) {
        log.debug("Upload too large on {}", logPath(request));
        return withCode(HttpStatus.CONTENT_TOO_LARGE, "File is too large", request, FILE_TOO_LARGE);
    }

    // Broken upload, e.g. cut off.
    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<ErrorResponse> handleMultipart(MultipartException ex, HttpServletRequest request) {
        log.debug("Invalid multipart request on {}", logPath(request));
        return build(HttpStatus.BAD_REQUEST, "Invalid file upload", request);
    }

    // ---- Security errors thrown inside controllers (e.g. @PreAuthorize) ----

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        // Same rule as Spring Security: not logged in → 401, logged in but not allowed → 403.
        if (isAnonymous(SecurityContextHolder.getContext().getAuthentication())) {
            log.debug("Access denied (not logged in) on {}", logPath(request));
            return build(HttpStatus.UNAUTHORIZED, SecurityErrorHandler.AUTHENTICATION_REQUIRED_MESSAGE, request);
        }
        log.debug("Access denied on {}", logPath(request));
        return build(HttpStatus.FORBIDDEN, SecurityErrorHandler.ACCESS_DENIED_MESSAGE, request);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ErrorResponse> handleAuthentication(AuthenticationException ex, HttpServletRequest request) {
        log.debug("Authentication failed on {}", logPath(request));
        return build(HttpStatus.UNAUTHORIZED, SecurityErrorHandler.AUTHENTICATION_REQUIRED_MESSAGE, request);
    }

    // ---- Database ----

    // Unique key or foreign key broken. Never send SQL details to the client.
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleDataIntegrity(DataIntegrityViolationException ex,
            HttpServletRequest request) {
        log.warn("Data integrity violation on {} {}: {}", request.getMethod(), logPath(request),
                ex.getMostSpecificCause().getClass().getSimpleName());
        return build(HttpStatus.CONFLICT, "The request conflicts with existing data", request);
    }

    // ---- Everything else ----

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex, HttpServletRequest request) {
        // Spring exceptions that already carry a status (e.g. 406) keep it, with a generic message.
        if (ex instanceof org.springframework.web.ErrorResponse springError) {
            HttpStatus status = HttpStatus.resolve(springError.getStatusCode().value());
            if (status != null && !status.is5xxServerError()) {
                log.debug("{} on {}: {}", status.value(), logPath(request), ex.getClass().getSimpleName());
                return build(status, status.getReasonPhrase(), request);
            }
        }
        log.error("Unexpected error on {} {}", request.getMethod(), logPath(request), ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "Something went wrong", request);
    }

    // ---- Helpers ----

    // Same as build, plus an optional machine-readable code (null = left out)
    private ResponseEntity<ErrorResponse> withCode(HttpStatus status, String message, HttpServletRequest request,
            String code) {
        return ResponseEntity.status(status).body(ErrorResponse.withCode(status, message, request.getRequestURI(), code));
    }

    private ResponseEntity<ErrorResponse> build(HttpStatus status, String message, HttpServletRequest request) {
        return build(status, message, request, null);
    }

    private ResponseEntity<ErrorResponse> build(HttpStatus status, String message, HttpServletRequest request,
            List<FieldError> fieldErrors) {
        return ResponseEntity.status(status).body(ErrorResponse.of(status, message, request.getRequestURI(), fieldErrors));
    }

    private static boolean isAnonymous(Authentication authentication) {
        return authentication == null
                || authentication instanceof AnonymousAuthenticationToken
                || !authentication.isAuthenticated();
    }

    // "createBooking.request.email" → "email"
    private static String lastNodeName(Path path) {
        String name = null;
        for (Path.Node node : path) {
            name = node.getName();
        }
        return name;
    }

    // For log lines only; error bodies keep the real path (the caller already has the token)
    static String logPath(String uri) {
        return uri == null ? null : RSVP_TOKEN.matcher(uri).replaceFirst("$1***");
    }

    private static String logPath(HttpServletRequest request) {
        return logPath(request.getRequestURI());
    }
}

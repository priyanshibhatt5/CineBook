package com.cinebook.shared.error;

import com.cinebook.shared.web.TraceIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Produces consistent RFC 7807 {@link ProblemDetail} payloads across all REST endpoints.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final String ERROR_TYPE_BASE = "https://cinebook.local/errors/";

    private final Clock clock;

    public GlobalExceptionHandler(Clock clock) {
        this.clock = clock;
    }

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ProblemDetail> handleApiException(ApiException ex, HttpServletRequest request) {
        ApiErrorCode code = ex.getErrorCode();
        if (code.getStatus().is5xxServerError()) {
            log.error("API error code={} path={} message={}", code.name(), request.getRequestURI(), ex.getMessage());
        } else {
            log.debug("API client error code={} path={} message={}", code.name(), request.getRequestURI(), ex.getMessage());
        }
        return buildResponse(code, ex.getMessage(), request, ex.getDetails());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        List<Map<String, String>> fieldErrors = ex.getBindingResult().getFieldErrors().stream()
                .map(this::toFieldError)
                .toList();
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("fields", fieldErrors);
        return buildResponse(
                ApiErrorCode.VALIDATION_FAILED,
                "One or more fields failed validation.",
                request,
                details
        );
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ProblemDetail> handleUnreadableBody(HttpMessageNotReadableException ex, HttpServletRequest request) {
        return buildResponse(
                ApiErrorCode.INVALID_REQUEST,
                "Request body is malformed or unreadable.",
                request,
                Map.of()
        );
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ProblemDetail> handleNotFound(NoResourceFoundException ex, HttpServletRequest request) {
        return buildResponse(
                ApiErrorCode.RESOURCE_NOT_FOUND,
                "The requested resource was not found.",
                request,
                Map.of()
        );
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ProblemDetail> handleMethodNotAllowed(HttpRequestMethodNotSupportedException ex, HttpServletRequest request) {
        return buildResponse(
                ApiErrorCode.METHOD_NOT_ALLOWED,
                ex.getMessage(),
                request,
                Map.of()
        );
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ProblemDetail> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        return buildResponse(
                ApiErrorCode.ACCESS_DENIED,
                "You do not have permission to perform this action.",
                request,
                Map.of()
        );
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ProblemDetail> handleAuthentication(AuthenticationException ex, HttpServletRequest request) {
        return buildResponse(
                ApiErrorCode.INVALID_CREDENTIALS,
                "Authentication is required or credentials are invalid.",
                request,
                Map.of()
        );
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unhandled exception path={} traceId={}", request.getRequestURI(), currentTraceId(), ex);
        return buildResponse(
                ApiErrorCode.INTERNAL_ERROR,
                "An unexpected error occurred. Reference the traceId when contacting support.",
                request,
                Map.of()
        );
    }

    private ResponseEntity<ProblemDetail> buildResponse(
            ApiErrorCode errorCode,
            String detail,
            HttpServletRequest request,
            Map<String, Object> details
    ) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(errorCode.getStatus(), detail);
        problem.setTitle(errorCode.getDefaultTitle());
        problem.setType(URI.create(ERROR_TYPE_BASE + errorCode.name().toLowerCase().replace('_', '-')));
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", errorCode.name());
        problem.setProperty("traceId", currentTraceId());
        problem.setProperty("timestamp", Instant.now(clock).toString());
        if (details != null && !details.isEmpty()) {
            problem.setProperty("details", details);
        }
        return ResponseEntity.status(errorCode.getStatus()).body(problem);
    }

    private Map<String, String> toFieldError(FieldError error) {
        Map<String, String> item = new LinkedHashMap<>();
        item.put("field", error.getField());
        item.put("message", error.getDefaultMessage() == null ? "Invalid value" : error.getDefaultMessage());
        return item;
    }

    private String currentTraceId() {
        String traceId = MDC.get(TraceIdFilter.MDC_TRACE_ID);
        return traceId == null || traceId.isBlank() ? "unavailable" : traceId;
    }
}

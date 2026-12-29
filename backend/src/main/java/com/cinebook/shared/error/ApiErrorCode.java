package com.cinebook.shared.error;

import org.springframework.http.HttpStatus;

/**
 * Canonical RFC 7807 error codes defined in CineBook Architecture Specification v1.1.
 */
public enum ApiErrorCode {
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "Validation failed"),
    INVALID_REQUEST(HttpStatus.BAD_REQUEST, "Invalid request"),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "Invalid credentials"),
    TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "Authentication token expired"),
    ACCESS_DENIED(HttpStatus.FORBIDDEN, "Access denied"),
    LOCK_OWNERSHIP_INVALID(HttpStatus.FORBIDDEN, "Seat lock ownership invalid"),
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "Resource not found"),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "HTTP method not allowed"),
    EMAIL_ALREADY_EXISTS(HttpStatus.CONFLICT, "Email already registered"),
    DUPLICATE_MOVIE_SLUG(HttpStatus.CONFLICT, "Movie slug already exists"),
    DUPLICATE_GENRE(HttpStatus.CONFLICT, "Genre already exists"),
    DUPLICATE_SCREEN_NAME(HttpStatus.CONFLICT, "Screen name already exists in this theatre"),
    DUPLICATE_SEAT(HttpStatus.CONFLICT, "Duplicate physical seat identifier or position"),
    SEAT_ALREADY_LOCKED(HttpStatus.CONFLICT, "One or more seats are already locked"),
    SEAT_UNAVAILABLE(HttpStatus.CONFLICT, "One or more seats are unavailable"),
    LOCK_EXPIRED(HttpStatus.CONFLICT, "Seat lock has expired"),
    CANCELLATION_CUTOFF_PASSED(HttpStatus.CONFLICT, "Cancellation cutoff has passed"),
    INVALID_STATE_TRANSITION(HttpStatus.CONFLICT, "Invalid state transition"),
    SHOW_OVERLAP(HttpStatus.CONFLICT, "Show overlaps an existing scheduled show"),
    IDEMPOTENCY_CONFLICT(HttpStatus.CONFLICT, "Idempotency key reused with a different request"),
    TICKET_ALREADY_USED(HttpStatus.CONFLICT, "Ticket has already been used"),
    RATE_LIMIT_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "Rate limit exceeded"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected internal server error"),
    SEAT_LOCK_SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Seat locking service unavailable"),
    PAYMENT_GATEWAY_TIMEOUT(HttpStatus.GATEWAY_TIMEOUT, "Payment gateway timed out");

    private final HttpStatus status;
    private final String defaultTitle;

    ApiErrorCode(HttpStatus status, String defaultTitle) {
        this.status = status;
        this.defaultTitle = defaultTitle;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getDefaultTitle() {
        return defaultTitle;
    }
}

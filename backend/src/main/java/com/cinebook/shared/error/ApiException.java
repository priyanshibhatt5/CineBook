package com.cinebook.shared.error;

import java.util.Collections;
import java.util.Map;

/**
 * Base runtime exception mapped directly to an RFC 7807 {@code ProblemDetail} response.
 */
public class ApiException extends RuntimeException {

    private final ApiErrorCode errorCode;
    private final Map<String, Object> details;

    public ApiException(ApiErrorCode errorCode, String message) {
        this(errorCode, message, Collections.emptyMap());
    }

    public ApiException(ApiErrorCode errorCode, String message, Map<String, Object> details) {
        super(message);
        this.errorCode = errorCode;
        this.details = details == null ? Collections.emptyMap() : Map.copyOf(details);
    }

    public ApiErrorCode getErrorCode() {
        return errorCode;
    }

    public Map<String, Object> getDetails() {
        return details;
    }
}

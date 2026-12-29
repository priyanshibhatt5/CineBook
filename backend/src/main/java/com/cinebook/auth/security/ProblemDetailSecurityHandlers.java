package com.cinebook.auth.security;

import com.cinebook.shared.error.ApiErrorCode;
import com.cinebook.shared.web.TraceIdFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

/**
 * Ensures Spring Security 401/403 filter-level errors follow CineBook's RFC 7807
 * {@link ProblemDetail} structure with {@code code}, {@code traceId}, and {@code timestamp}.
 */
@Component
public class ProblemDetailSecurityHandlers implements AuthenticationEntryPoint, AccessDeniedHandler {

    private static final Logger log = LoggerFactory.getLogger(ProblemDetailSecurityHandlers.class);
    private static final String ERROR_TYPE_BASE = "https://cinebook.local/errors/";

    private final ObjectMapper objectMapper;
    private final Clock clock;

    public ProblemDetailSecurityHandlers(ObjectMapper objectMapper, Clock clock) {
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException authException
    ) throws IOException {
        String traceId = currentTraceId();
        log.warn(
                "Unauthorized request method={} path={} exception={} traceId={}",
                request.getMethod(),
                request.getRequestURI(),
                authException == null ? "none" : authException.getClass().getSimpleName(),
                traceId
        );
        writeProblem(
                request,
                response,
                ApiErrorCode.INVALID_CREDENTIALS,
                "Authentication is required or the access token is invalid/expired."
        );
    }

    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException accessDeniedException
    ) throws IOException {
        writeProblem(
                request,
                response,
                ApiErrorCode.ACCESS_DENIED,
                "You do not have permission to perform this action."
        );
    }

    private void writeProblem(
            HttpServletRequest request,
            HttpServletResponse response,
            ApiErrorCode errorCode,
            String detail
    ) throws IOException {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(errorCode.getStatus(), detail);
        problem.setTitle(errorCode.getDefaultTitle());
        problem.setType(URI.create(ERROR_TYPE_BASE + errorCode.name().toLowerCase().replace('_', '-')));
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", errorCode.name());
        problem.setProperty("traceId", currentTraceId());
        problem.setProperty("timestamp", Instant.now(clock).toString());

        response.setStatus(errorCode.getStatus().value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        objectMapper.writeValue(response.getWriter(), problem);
    }

    private String currentTraceId() {
        String traceId = MDC.get(TraceIdFilter.MDC_TRACE_ID);
        return (traceId == null || traceId.isBlank()) ? "unavailable" : traceId;
    }
}

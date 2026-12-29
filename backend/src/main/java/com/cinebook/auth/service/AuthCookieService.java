package com.cinebook.auth.service;

import com.cinebook.auth.config.SecurityProperties;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.Optional;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/**
 * Manages the HttpOnly, SameSite=Strict refresh-token cookie lifecycle.
 */
@Component
public class AuthCookieService {

    private final SecurityProperties.RefreshToken config;

    public AuthCookieService(SecurityProperties properties) {
        this.config = properties.refreshToken();
    }

    public ResponseCookie buildRefreshCookie(String rawRefreshToken) {
        return ResponseCookie.from(config.cookieName(), rawRefreshToken)
                .httpOnly(true)
                .secure(config.cookieSecure())
                .sameSite(config.sameSite())
                .path(config.cookiePath())
                .maxAge(config.ttl())
                .build();
    }

    public ResponseCookie clearRefreshCookie() {
        return ResponseCookie.from(config.cookieName(), "")
                .httpOnly(true)
                .secure(config.cookieSecure())
                .sameSite(config.sameSite())
                .path(config.cookiePath())
                .maxAge(Duration.ZERO)
                .build();
    }

    public Optional<String> extractRefreshToken(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return Optional.empty();
        }
        for (Cookie cookie : cookies) {
            if (config.cookieName().equals(cookie.getName())) {
                String value = cookie.getValue();
                return (value == null || value.isBlank()) ? Optional.empty() : Optional.of(value);
            }
        }
        return Optional.empty();
    }
}

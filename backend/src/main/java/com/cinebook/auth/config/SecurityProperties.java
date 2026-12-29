package com.cinebook.auth.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.security")
public record SecurityProperties(
        Jwt jwt,
        RefreshToken refreshToken,
        Csrf csrf,
        PasswordReset passwordReset,
        RateLimit rateLimit
) {
    public record Jwt(String secret, String issuer, Duration accessTokenTtl) {
    }

    public record RefreshToken(
            Duration ttl,
            String cookieName,
            String cookiePath,
            boolean cookieSecure,
            String sameSite
    ) {
    }

    public record Csrf(boolean cookieSecure) {
    }

    public record PasswordReset(Duration ttl, String mailFrom) {
    }

    public record RateLimit(
            int loginMaxAttempts,
            Duration loginWindow,
            int forgotPasswordMaxAttempts,
            Duration forgotPasswordWindow
    ) {
    }
}

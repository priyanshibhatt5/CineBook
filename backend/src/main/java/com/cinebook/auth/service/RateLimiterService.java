package com.cinebook.auth.service;

import com.cinebook.auth.config.SecurityProperties;
import com.cinebook.shared.error.ApiErrorCode;
import com.cinebook.shared.error.ApiException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Fixed-window rate limiter for login and password-reset endpoints.
 * Uses Redis INCR+EXPIRE when available, falling back to an in-memory window
 * counter so local auth tests stay protected if Redis is unreachable.
 */
@Service
public class RateLimiterService {

    private static final Logger log = LoggerFactory.getLogger(RateLimiterService.class);

    private final StringRedisTemplate redisTemplate;
    private final SecurityProperties.RateLimit config;
    private final Clock clock;
    private final Map<String, WindowCounter> localCounters = new ConcurrentHashMap<>();

    public RateLimiterService(
            StringRedisTemplate redisTemplate,
            SecurityProperties properties,
            Clock clock
    ) {
        this.redisTemplate = redisTemplate;
        this.config = properties.rateLimit();
        this.clock = clock;
    }

    public void checkLoginLimit(String clientIp, String email) {
        String key = "rl:login:" + normalize(clientIp) + ":" + normalize(email);
        enforce(key, config.loginMaxAttempts(), config.loginWindow(), "Too many login attempts. Please try again later.");
    }

    public void checkForgotPasswordLimit(String clientIp, String email) {
        String key = "rl:reset:" + normalize(clientIp) + ":" + normalize(email);
        enforce(
                key,
                config.forgotPasswordMaxAttempts(),
                config.forgotPasswordWindow(),
                "Too many password reset requests. Please try again later."
        );
    }

    private void enforce(String key, int maxAttempts, Duration window, String message) {
        long count = increment(key, window);
        if (count > maxAttempts) {
            throw new ApiException(
                    ApiErrorCode.RATE_LIMIT_EXCEEDED,
                    message,
                    Map.of("retryAfterSeconds", window.toSeconds())
            );
        }
    }

    private long increment(String key, Duration window) {
        try {
            Long value = redisTemplate.opsForValue().increment(key);
            if (value != null && value == 1L) {
                redisTemplate.expire(key, window);
            }
            return value == null ? 1L : value;
        } catch (Exception ex) {
            log.warn("Redis rate limiter unavailable for key prefix; using local fallback: {}", ex.getClass().getSimpleName());
            return incrementLocal(key, window);
        }
    }

    private long incrementLocal(String key, Duration window) {
        Instant now = Instant.now(clock);
        WindowCounter updated = localCounters.compute(key, (k, existing) -> {
            if (existing == null || !existing.expiresAt().isAfter(now)) {
                return new WindowCounter(1L, now.plus(window));
            }
            return new WindowCounter(existing.count() + 1L, existing.expiresAt());
        });
        return updated.count();
    }

    private String normalize(String raw) {
        return raw == null ? "unknown" : raw.trim().toLowerCase();
    }

    private record WindowCounter(long count, Instant expiresAt) {
    }
}

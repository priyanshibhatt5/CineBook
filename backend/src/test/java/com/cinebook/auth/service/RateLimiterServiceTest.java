package com.cinebook.auth.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.cinebook.auth.config.SecurityProperties;
import com.cinebook.shared.error.ApiErrorCode;
import com.cinebook.shared.error.ApiException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class RateLimiterServiceTest {

    @Test
    @SuppressWarnings("unchecked")
    void enforcesLimitViaLocalFallbackWhenRedisUnavailable() {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.increment(anyString())).thenThrow(new RedisConnectionFailureException("down"));

        SecurityProperties properties = new SecurityProperties(
                new SecurityProperties.Jwt("unused", "https://cinebook.test", Duration.ofMinutes(15)),
                new SecurityProperties.RefreshToken(Duration.ofDays(7), "cinebook_refresh", "/api/v1/auth", false, "Strict"),
                new SecurityProperties.Csrf(false),
                new SecurityProperties.PasswordReset(Duration.ofMinutes(15), "no-reply@cinebook.test"),
                new SecurityProperties.RateLimit(2, Duration.ofMinutes(1), 2, Duration.ofMinutes(15))
        );
        RateLimiterService limiter = new RateLimiterService(
                redisTemplate,
                properties,
                Clock.fixed(Instant.parse("2026-12-28T17:00:00Z"), ZoneOffset.UTC)
        );

        assertThatCode(() -> limiter.checkLoginLimit("10.0.0.1", "user@example.com")).doesNotThrowAnyException();
        assertThatCode(() -> limiter.checkLoginLimit("10.0.0.1", "user@example.com")).doesNotThrowAnyException();
        assertThatThrownBy(() -> limiter.checkLoginLimit("10.0.0.1", "user@example.com"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ApiErrorCode.RATE_LIMIT_EXCEEDED);
    }
}

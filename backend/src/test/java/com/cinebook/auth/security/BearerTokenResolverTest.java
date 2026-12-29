package com.cinebook.auth.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.cinebook.auth.config.SecurityProperties;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;

class BearerTokenResolverTest {

    private BearerTokenResolver resolver;

    @BeforeEach
    void setUp() {
        SecurityProperties properties = new SecurityProperties(
                new SecurityProperties.Jwt("unused", "https://cinebook.test", Duration.ofMinutes(15)),
                new SecurityProperties.RefreshToken(Duration.ofDays(7), "cinebook_refresh", "/api/v1/auth", false, "Strict"),
                new SecurityProperties.Csrf(false),
                new SecurityProperties.PasswordReset(Duration.ofMinutes(15), "no-reply@cinebook.test"),
                new SecurityProperties.RateLimit(10, Duration.ofMinutes(1), 5, Duration.ofMinutes(15))
        );
        SecurityConfig config = new SecurityConfig(
                properties,
                mock(ProblemDetailSecurityHandlers.class),
                "http://localhost:5173",
                new MockEnvironment().withProperty("spring.profiles.active", "dev")
        );
        resolver = config.bearerTokenResolver();
    }

    @ParameterizedTest
    @CsvSource({
            "POST, /api/v1/auth/register",
            "POST, /api/v1/auth/login",
            "POST, /api/v1/auth/forgot-password",
            "POST, /api/v1/auth/reset-password",
            "GET, /api/v1/auth/csrf"
    })
    void ignoresBearerTokenOnPublicAuthEndpoints(String method, String path) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.addHeader("Authorization", "Bearer expired.or.malformed");

        assertThat(resolver.resolve(request)).isNull();
    }

    @ParameterizedTest
    @CsvSource({
            "GET, /api/v1/users/me",
            "PATCH, /api/v1/users/me",
            "GET, /api/v1/admin/users",
            "POST, /api/v1/auth/refresh",
            "POST, /api/v1/auth/logout",
            "GET, /api/v1/auth/register",
            "POST, /api/v1/auth/csrf"
    })
    void resolvesBearerTokenOnNonPublicAuthEndpoints(String method, String path) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.addHeader("Authorization", "Bearer some-token-value");

        assertThat(resolver.resolve(request)).isEqualTo("some-token-value");
    }

    @Test
    void respectsContextPathWhenMatchingPublicEndpoint() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/ctx/api/v1/auth/register");
        request.setContextPath("/ctx");
        request.addHeader("Authorization", "Bearer stale-token");

        assertThat(resolver.resolve(request)).isNull();
    }

    @Test
    void rejectsWildcardCorsOriginWhenCredentialsEnabled() {
        SecurityProperties properties = new SecurityProperties(
                new SecurityProperties.Jwt("unused", "https://cinebook.test", Duration.ofMinutes(15)),
                new SecurityProperties.RefreshToken(Duration.ofDays(7), "cinebook_refresh", "/api/v1/auth", false, "Strict"),
                new SecurityProperties.Csrf(false),
                new SecurityProperties.PasswordReset(Duration.ofMinutes(15), "no-reply@cinebook.test"),
                new SecurityProperties.RateLimit(10, Duration.ofMinutes(1), 5, Duration.ofMinutes(15))
        );
        assertThatThrownBy(() -> new SecurityConfig(
                properties,
                mock(ProblemDetailSecurityHandlers.class),
                "*",
                new MockEnvironment().withProperty("spring.profiles.active", "dev")
        )).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Wildcard");
    }
}

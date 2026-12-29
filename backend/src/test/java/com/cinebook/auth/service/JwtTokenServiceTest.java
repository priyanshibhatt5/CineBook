package com.cinebook.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cinebook.auth.config.SecurityProperties;
import com.cinebook.user.Role;
import com.cinebook.user.RoleName;
import com.cinebook.user.User;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

class JwtTokenServiceTest {

    private static final String ISSUER = "https://cinebook.test";
    private static final byte[] KEY_BYTES = "super-secret-test-key-must-be-at-least-32-bytes!".getBytes(StandardCharsets.UTF_8);

    private SecretKey secretKey;
    private SecurityProperties properties;
    private Instant now;
    private JwtTokenService jwtTokenService;
    private User user;

    @BeforeEach
    void setUp() {
        now = Instant.now();
        secretKey = new SecretKeySpec(KEY_BYTES, "HmacSHA256");
        properties = new SecurityProperties(
                new SecurityProperties.Jwt(Base64.getEncoder().encodeToString(KEY_BYTES), ISSUER, Duration.ofMinutes(15)),
                new SecurityProperties.RefreshToken(Duration.ofDays(7), "cinebook_refresh", "/api/v1/auth", false, "Strict"),
                new SecurityProperties.Csrf(false),
                new SecurityProperties.PasswordReset(Duration.ofMinutes(15), "no-reply@cinebook.test"),
                new SecurityProperties.RateLimit(10, Duration.ofMinutes(1), 5, Duration.ofMinutes(15))
        );
        NimbusJwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<>(secretKey));
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(secretKey).macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(ISSUER));
        jwtTokenService = new JwtTokenService(encoder, decoder, properties, Clock.fixed(now, ZoneOffset.UTC));

        user = new User(UUID.randomUUID(), "Jane Doe", "jane@example.com", "hash", now);
        user.addRole(new Role(UUID.randomUUID(), RoleName.CUSTOMER, "Customer"));
    }

    @Test
    void issuesAndValidatesAccessTokenWithClaims() {
        JwtTokenService.IssuedAccessToken issued = jwtTokenService.issueAccessToken(user);

        Jwt decoded = jwtTokenService.decodeAndValidate(issued.token());
        assertThat(decoded.getSubject()).isEqualTo(user.getId().toString());
        assertThat(decoded.getIssuer().toString()).isEqualTo(ISSUER);
        assertThat(decoded.getClaimAsStringList(JwtTokenService.CLAIM_ROLES)).containsExactly("CUSTOMER");
        assertThat(decoded.getClaimAsString(JwtTokenService.CLAIM_EMAIL)).isEqualTo("jane@example.com");
        assertThat(issued.expiresInSeconds()).isEqualTo(900L);
    }

    @Test
    void rejectsExpiredToken() {
        Instant past = now.minus(Duration.ofMinutes(30));
        NimbusJwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<>(secretKey));
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(secretKey).macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(ISSUER));
        JwtTokenService pastIssuer = new JwtTokenService(encoder, decoder, properties, Clock.fixed(past, ZoneOffset.UTC));

        String expired = pastIssuer.issueAccessToken(user).token();

        assertThatThrownBy(() -> jwtTokenService.decodeAndValidate(expired))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsTamperedToken() {
        String valid = jwtTokenService.issueAccessToken(user).token();
        String[] parts = valid.split("\\.");
        String tampered = parts[0] + "." + parts[1] + ".tamperedSignatureValue";

        assertThatThrownBy(() -> jwtTokenService.decodeAndValidate(tampered))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsWrongIssuerAndMalformedToken() {
        byte[] otherKey = "another-secret-test-key-at-least-32-bytes-long!".getBytes(StandardCharsets.UTF_8);
        SecurityProperties wrongIssuerProps = new SecurityProperties(
                new SecurityProperties.Jwt(Base64.getEncoder().encodeToString(otherKey), "https://evil.test", Duration.ofMinutes(15)),
                properties.refreshToken(),
                properties.csrf(),
                properties.passwordReset(),
                properties.rateLimit()
        );
        NimbusJwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<>(secretKey));
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(secretKey).macAlgorithm(MacAlgorithm.HS256).build();
        JwtTokenService wrongIssuerService = new JwtTokenService(encoder, decoder, wrongIssuerProps, Clock.fixed(now, ZoneOffset.UTC));

        String wrongIssuerToken = wrongIssuerService.issueAccessToken(user).token();

        assertThatThrownBy(() -> jwtTokenService.decodeAndValidate(wrongIssuerToken))
                .isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> jwtTokenService.decodeAndValidate("not-a-jwt"))
                .isInstanceOf(JwtException.class);
    }
}

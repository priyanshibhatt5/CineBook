package com.cinebook.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cinebook.auth.config.SecurityProperties;
import com.cinebook.auth.dto.AuthDtos.LoginRequest;
import com.cinebook.auth.dto.AuthDtos.RegisterRequest;
import com.cinebook.auth.dto.AuthDtos.ResetPasswordRequest;
import com.cinebook.auth.entity.PasswordResetToken;
import com.cinebook.auth.entity.RefreshRevokeReason;
import com.cinebook.auth.repository.PasswordResetTokenRepository;
import com.cinebook.shared.error.ApiErrorCode;
import com.cinebook.shared.error.ApiException;
import com.cinebook.user.Role;
import com.cinebook.user.RoleName;
import com.cinebook.user.RoleRepository;
import com.cinebook.user.User;
import com.cinebook.user.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-28T17:00:00Z");

    @Mock
    private UserRepository userRepository;
    @Mock
    private RoleRepository roleRepository;
    @Mock
    private PasswordResetTokenRepository passwordResetTokenRepository;
    @Mock
    private JwtTokenService jwtTokenService;
    @Mock
    private RefreshTokenService refreshTokenService;
    @Mock
    private PasswordResetEmailService resetEmailService;
    @Mock
    private RateLimiterService rateLimiterService;

    private PasswordEncoder passwordEncoder;
    private TokenHashService tokenHashService;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder(4); // fast cost for unit tests only
        tokenHashService = new TokenHashService();
        SecurityProperties properties = new SecurityProperties(
                new SecurityProperties.Jwt("unused", "https://cinebook.test", Duration.ofMinutes(15)),
                new SecurityProperties.RefreshToken(Duration.ofDays(7), "cinebook_refresh", "/api/v1/auth", false, "Strict"),
                new SecurityProperties.Csrf(false),
                new SecurityProperties.PasswordReset(Duration.ofMinutes(15), "no-reply@cinebook.test"),
                new SecurityProperties.RateLimit(10, Duration.ofMinutes(1), 5, Duration.ofMinutes(15))
        );
        authService = new AuthService(
                userRepository,
                roleRepository,
                passwordResetTokenRepository,
                passwordEncoder,
                jwtTokenService,
                refreshTokenService,
                tokenHashService,
                resetEmailService,
                rateLimiterService,
                properties,
                Clock.fixed(NOW, ZoneOffset.UTC)
        );
    }

    @Test
    void registerHashesPasswordAndAssignsOnlyCustomerRole() {
        Role customerRole = new Role(UUID.randomUUID(), RoleName.CUSTOMER, "Customer");
        when(userRepository.existsByEmailIgnoreCase("alice@example.com")).thenReturn(false);
        when(roleRepository.findByName(RoleName.CUSTOMER)).thenReturn(Optional.of(customerRole));
        when(jwtTokenService.issueAccessToken(any(User.class)))
                .thenReturn(new JwtTokenService.IssuedAccessToken("jwt-token", NOW.plusSeconds(900), 900));
        when(refreshTokenService.issueNewFamily(any(User.class), any(), any()))
                .thenReturn(new RefreshTokenService.IssuedRefreshToken(UUID.randomUUID(), "raw-refresh", NOW.plus(Duration.ofDays(7))));

        AuthService.AuthSessionResult result = authService.register(
                new RegisterRequest("Alice Smith", "Alice@Example.com", "Strong@123"),
                "127.0.0.1",
                "JUnit"
        );

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        User saved = userCaptor.getValue();

        assertThat(saved.getEmail()).isEqualTo("alice@example.com");
        assertThat(saved.getPasswordHash()).isNotEqualTo("Strong@123");
        assertThat(passwordEncoder.matches("Strong@123", saved.getPasswordHash())).isTrue();
        assertThat(saved.getRoles()).extracting(Role::getName).containsExactly(RoleName.CUSTOMER);
        assertThat(result.response().accessToken()).isEqualTo("jwt-token");
        assertThat(result.rawRefreshToken()).isEqualTo("raw-refresh");
    }

    @Test
    void registerRejectsDuplicateEmailWithConflict() {
        when(userRepository.existsByEmailIgnoreCase("dup@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(
                new RegisterRequest("Dup User", "dup@example.com", "Strong@123"),
                "127.0.0.1",
                "JUnit"
        ))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ApiErrorCode.EMAIL_ALREADY_EXISTS);

        verify(userRepository, never()).save(any());
    }

    @Test
    void loginWithInvalidPasswordThrowsGenericInvalidCredentials() {
        User user = new User(UUID.randomUUID(), "Bob", "bob@example.com", passwordEncoder.encode("Right@123"), NOW);
        when(userRepository.findByEmailIgnoreCase("bob@example.com")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> authService.login(new LoginRequest("bob@example.com", "Wrong@123"), "127.0.0.1", "JUnit"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ApiErrorCode.INVALID_CREDENTIALS);
    }

    @Test
    void forgotPasswordForUnknownEmailSilentlyReturnsWithoutSendingMail() {
        when(userRepository.findByEmailIgnoreCase("nobody@example.com")).thenReturn(Optional.empty());

        authService.requestPasswordReset("nobody@example.com", "127.0.0.1");

        verify(passwordResetTokenRepository, never()).save(any());
        verify(resetEmailService, never()).sendResetLink(any(), any(), any());
    }

    @Test
    void resetPasswordConsumesTokenAndRevokesAllRefreshTokens() {
        User user = new User(UUID.randomUUID(), "Eve", "eve@example.com", passwordEncoder.encode("OldPass@1"), NOW);
        String rawReset = "single-use-reset-token";
        String hash = tokenHashService.sha256Hex(rawReset);
        PasswordResetToken resetToken = new PasswordResetToken(
                UUID.randomUUID(), user, hash, NOW.minusSeconds(60), NOW.plusSeconds(300)
        );
        when(passwordResetTokenRepository.findByTokenHashForUpdate(hash)).thenReturn(Optional.of(resetToken));

        authService.resetPassword(new ResetPasswordRequest(rawReset, "NewPass@2"));

        assertThat(resetToken.isConsumed()).isTrue();
        assertThat(passwordEncoder.matches("NewPass@2", user.getPasswordHash())).isTrue();
        verify(refreshTokenService).revokeAllForUser(eq(user.getId()), eq(RefreshRevokeReason.PASSWORD_RESET));
    }

    @Test
    void resetPasswordRejectsAlreadyConsumedAndExpiredTokens() {
        User user = new User(UUID.randomUUID(), "Eve", "eve@example.com", "hash", NOW);

        String usedRaw = "used-token";
        PasswordResetToken used = new PasswordResetToken(UUID.randomUUID(), user, tokenHashService.sha256Hex(usedRaw), NOW.minusSeconds(60), NOW.plusSeconds(300));
        used.consume(NOW.minusSeconds(10));
        when(passwordResetTokenRepository.findByTokenHashForUpdate(tokenHashService.sha256Hex(usedRaw))).thenReturn(Optional.of(used));

        assertThatThrownBy(() -> authService.resetPassword(new ResetPasswordRequest(usedRaw, "NewPass@2")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ApiErrorCode.INVALID_REQUEST);

        String expiredRaw = "expired-token";
        PasswordResetToken expired = new PasswordResetToken(UUID.randomUUID(), user, tokenHashService.sha256Hex(expiredRaw), NOW.minusSeconds(900), NOW.minusSeconds(1));
        when(passwordResetTokenRepository.findByTokenHashForUpdate(tokenHashService.sha256Hex(expiredRaw))).thenReturn(Optional.of(expired));

        assertThatThrownBy(() -> authService.resetPassword(new ResetPasswordRequest(expiredRaw, "NewPass@2")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ApiErrorCode.INVALID_REQUEST);
    }
}

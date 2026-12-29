package com.cinebook.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cinebook.auth.config.SecurityProperties;
import com.cinebook.auth.entity.RefreshRevokeReason;
import com.cinebook.auth.entity.RefreshToken;
import com.cinebook.auth.repository.RefreshTokenRepository;
import com.cinebook.shared.error.ApiErrorCode;
import com.cinebook.shared.error.ApiException;
import com.cinebook.user.User;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-28T17:00:00Z");

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    private TokenHashService tokenHashService;
    private RefreshTokenService service;
    private User user;

    @BeforeEach
    void setUp() {
        tokenHashService = new TokenHashService();
        SecurityProperties properties = new SecurityProperties(
                new SecurityProperties.Jwt("unused", "https://cinebook.test", Duration.ofMinutes(15)),
                new SecurityProperties.RefreshToken(Duration.ofDays(7), "cinebook_refresh", "/api/v1/auth", false, "Strict"),
                new SecurityProperties.Csrf(false),
                new SecurityProperties.PasswordReset(Duration.ofMinutes(15), "no-reply@cinebook.test"),
                new SecurityProperties.RateLimit(10, Duration.ofMinutes(1), 5, Duration.ofMinutes(15))
        );
        service = new RefreshTokenService(refreshTokenRepository, tokenHashService, properties, Clock.fixed(NOW, ZoneOffset.UTC));
        user = new User(UUID.randomUUID(), "Jane Doe", "jane@example.com", "hash", NOW);
    }

    @Test
    void rotateRevokesOldTokenAndLinksReplacement() {
        String rawOld = "old-opaque-token";
        String hashOld = tokenHashService.sha256Hex(rawOld);
        UUID familyId = UUID.randomUUID();
        RefreshToken existing = new RefreshToken(
                UUID.randomUUID(), user, hashOld, familyId, NOW.minusSeconds(60), NOW.plus(Duration.ofDays(7)), "127.0.0.1", "agent"
        );
        when(refreshTokenRepository.findByTokenHashForUpdate(hashOld)).thenReturn(Optional.of(existing));
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));

        RefreshTokenService.RotationResult result = service.rotate(rawOld, "127.0.0.1", "agent");

        assertThat(existing.isRevoked()).isTrue();
        assertThat(existing.getRevokeReason()).isEqualTo(RefreshRevokeReason.ROTATED);
        assertThat(existing.getReplacedById()).isEqualTo(result.newRefreshToken().entityId());
        assertThat(result.newRefreshToken().rawToken()).isNotEqualTo(rawOld);
    }

    @Test
    void reuseOfRevokedTokenRevokesEntireFamily() {
        String rawReused = "reused-token";
        String hashReused = tokenHashService.sha256Hex(rawReused);
        UUID familyId = UUID.randomUUID();
        RefreshToken alreadyRotated = new RefreshToken(
                UUID.randomUUID(), user, hashReused, familyId, NOW.minusSeconds(120), NOW.plus(Duration.ofDays(7)), "127.0.0.1", "agent"
        );
        alreadyRotated.revoke(RefreshRevokeReason.ROTATED, NOW.minusSeconds(60), UUID.randomUUID());

        when(refreshTokenRepository.findByTokenHashForUpdate(hashReused)).thenReturn(Optional.of(alreadyRotated));

        assertThatThrownBy(() -> service.rotate(rawReused, "127.0.0.1", "agent"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ApiErrorCode.TOKEN_EXPIRED);

        verify(refreshTokenRepository).revokeActiveByFamilyId(eq(familyId), eq(RefreshRevokeReason.REUSE_DETECTED), eq(NOW));
    }

    @Test
    void expiredRefreshTokenIsRejectedAndMarkedExpired() {
        String rawExpired = "expired-token";
        String hashExpired = tokenHashService.sha256Hex(rawExpired);
        RefreshToken expired = new RefreshToken(
                UUID.randomUUID(), user, hashExpired, UUID.randomUUID(), NOW.minus(Duration.ofDays(8)), NOW.minusSeconds(1), "127.0.0.1", "agent"
        );
        when(refreshTokenRepository.findByTokenHashForUpdate(hashExpired)).thenReturn(Optional.of(expired));

        assertThatThrownBy(() -> service.rotate(rawExpired, "127.0.0.1", "agent"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ApiErrorCode.TOKEN_EXPIRED);

        assertThat(expired.getRevokeReason()).isEqualTo(RefreshRevokeReason.EXPIRED);
    }

    @Test
    void logoutRevokesMatchingToken() {
        String raw = "active-logout-token";
        String hash = tokenHashService.sha256Hex(raw);
        RefreshToken token = new RefreshToken(
                UUID.randomUUID(), user, hash, UUID.randomUUID(), NOW.minusSeconds(10), NOW.plus(Duration.ofDays(7)), "127.0.0.1", "agent"
        );
        when(refreshTokenRepository.findByTokenHashForUpdate(hash)).thenReturn(Optional.of(token));

        service.revokeOnLogout(raw);

        assertThat(token.isRevoked()).isTrue();
        assertThat(token.getRevokeReason()).isEqualTo(RefreshRevokeReason.LOGOUT);
    }
}

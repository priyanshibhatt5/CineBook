package com.cinebook.auth.service;

import com.cinebook.auth.config.SecurityProperties;
import com.cinebook.auth.entity.RefreshRevokeReason;
import com.cinebook.auth.entity.RefreshToken;
import com.cinebook.auth.repository.RefreshTokenRepository;
import com.cinebook.shared.error.ApiErrorCode;
import com.cinebook.shared.error.ApiException;
import com.cinebook.user.User;
import com.cinebook.user.UserStatus;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages opaque refresh tokens with SHA-256 hashing, pessimistic row-locked
 * rotation, and reuse-detection family revocation.
 */
@Service
public class RefreshTokenService {

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenService.class);

    private final RefreshTokenRepository refreshTokenRepository;
    private final TokenHashService tokenHashService;
    private final SecurityProperties.RefreshToken config;
    private final Clock clock;

    public RefreshTokenService(
            RefreshTokenRepository refreshTokenRepository,
            TokenHashService tokenHashService,
            SecurityProperties properties,
            Clock clock
    ) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.tokenHashService = tokenHashService;
        this.config = properties.refreshToken();
        this.clock = clock;
    }

    @Transactional
    public IssuedRefreshToken issueNewFamily(User user, String ipAddress, String userAgent) {
        return persistToken(user, UUID.randomUUID(), ipAddress, userAgent, Instant.now(clock));
    }

    /**
     * Rotates a refresh token atomically under a PESSIMISTIC_WRITE lock.
     * {@code noRollbackFor = ApiException.class} ensures family revocation commits
     * when token reuse is detected.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public RotationResult rotate(String rawToken, String ipAddress, String userAgent) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new ApiException(ApiErrorCode.TOKEN_EXPIRED, "Refresh token is missing.");
        }

        Instant now = Instant.now(clock);
        String tokenHash = tokenHashService.sha256Hex(rawToken);
        RefreshToken current = refreshTokenRepository.findByTokenHashForUpdate(tokenHash)
                .orElseThrow(() -> new ApiException(ApiErrorCode.TOKEN_EXPIRED, "Refresh token is invalid."));

        if (current.isRevoked()) {
            // Replay of an already-rotated/revoked token compromises the entire family.
            int revokedCount = refreshTokenRepository.revokeActiveByFamilyId(
                    current.getFamilyId(),
                    RefreshRevokeReason.REUSE_DETECTED,
                    now
            );
            log.warn(
                    "Refresh token reuse detected familyId={} userId={} revokedActiveTokens={}",
                    current.getFamilyId(),
                    current.getUser().getId(),
                    revokedCount
            );
            throw new ApiException(ApiErrorCode.TOKEN_EXPIRED, "Refresh token has been revoked.");
        }

        if (current.isExpired(now)) {
            current.revoke(RefreshRevokeReason.EXPIRED, now, null);
            throw new ApiException(ApiErrorCode.TOKEN_EXPIRED, "Refresh token has expired.");
        }

        User user = current.getUser();
        if (user.getStatus() != UserStatus.ACTIVE) {
            current.revoke(RefreshRevokeReason.ADMIN_REVOKED, now, null);
            throw new ApiException(ApiErrorCode.ACCESS_DENIED, "User account is not active.");
        }

        IssuedRefreshToken replacement = persistToken(user, current.getFamilyId(), ipAddress, userAgent, now);
        current.revoke(RefreshRevokeReason.ROTATED, now, replacement.entityId());
        return new RotationResult(user, replacement);
    }

    @Transactional
    public void revokeOnLogout(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return;
        }
        String tokenHash = tokenHashService.sha256Hex(rawToken);
        Instant now = Instant.now(clock);
        refreshTokenRepository.findByTokenHashForUpdate(tokenHash)
                .ifPresent(token -> token.revoke(RefreshRevokeReason.LOGOUT, now, null));
    }

    @Transactional
    public int revokeAllForUser(UUID userId, RefreshRevokeReason reason) {
        return refreshTokenRepository.revokeActiveByUserId(userId, reason, Instant.now(clock));
    }

    private IssuedRefreshToken persistToken(
            User user,
            UUID familyId,
            String ipAddress,
            String userAgent,
            Instant now
    ) {
        String rawToken = tokenHashService.generateOpaqueToken();
        String tokenHash = tokenHashService.sha256Hex(rawToken);
        UUID tokenId = UUID.randomUUID();
        Instant expiresAt = now.plus(config.ttl());

        RefreshToken entity = new RefreshToken(
                tokenId,
                user,
                tokenHash,
                familyId,
                now,
                expiresAt,
                truncate(ipAddress, 64),
                truncate(userAgent, 512)
        );
        refreshTokenRepository.save(entity);
        return new IssuedRefreshToken(tokenId, rawToken, expiresAt);
    }

    private String truncate(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }

    public record IssuedRefreshToken(UUID entityId, String rawToken, Instant expiresAt) {
    }

    public record RotationResult(User user, IssuedRefreshToken newRefreshToken) {
    }
}

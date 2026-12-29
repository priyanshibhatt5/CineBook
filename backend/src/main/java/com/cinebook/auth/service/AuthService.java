package com.cinebook.auth.service;

import com.cinebook.auth.config.SecurityProperties;
import com.cinebook.auth.dto.AuthDtos.AuthResponse;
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
import com.cinebook.user.UserProfileDto;
import com.cinebook.user.UserRepository;
import com.cinebook.user.UserStatus;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;
    private final RefreshTokenService refreshTokenService;
    private final TokenHashService tokenHashService;
    private final PasswordResetEmailService resetEmailService;
    private final RateLimiterService rateLimiterService;
    private final SecurityProperties properties;
    private final Clock clock;

    public AuthService(
            UserRepository userRepository,
            RoleRepository roleRepository,
            PasswordResetTokenRepository passwordResetTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtTokenService jwtTokenService,
            RefreshTokenService refreshTokenService,
            TokenHashService tokenHashService,
            PasswordResetEmailService resetEmailService,
            RateLimiterService rateLimiterService,
            SecurityProperties properties,
            Clock clock
    ) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.passwordResetTokenRepository = passwordResetTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
        this.refreshTokenService = refreshTokenService;
        this.tokenHashService = tokenHashService;
        this.resetEmailService = resetEmailService;
        this.rateLimiterService = rateLimiterService;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public AuthSessionResult register(RegisterRequest request, String ipAddress, String userAgent) {
        String normalizedEmail = request.email().trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ApiException(ApiErrorCode.EMAIL_ALREADY_EXISTS, "An account with this email already exists.");
        }

        Role customerRole = roleRepository.findByName(RoleName.CUSTOMER)
                .orElseThrow(() -> new IllegalStateException("Default CUSTOMER role is missing from database."));

        Instant now = Instant.now(clock);
        String passwordHash = passwordEncoder.encode(request.password());
        User user = new User(UUID.randomUUID(), request.fullName().trim(), normalizedEmail, passwordHash, now);
        user.addRole(customerRole);
        userRepository.save(user);

        return createSession(user, ipAddress, userAgent);
    }

    @Transactional
    public AuthSessionResult login(LoginRequest request, String ipAddress, String userAgent) {
        String normalizedEmail = request.email().trim().toLowerCase();
        rateLimiterService.checkLoginLimit(ipAddress, normalizedEmail);

        Optional<User> maybeUser = userRepository.findByEmailIgnoreCase(normalizedEmail);
        if (maybeUser.isEmpty()) {
            // Execute dummy BCrypt comparison to reduce email-enumeration timing side channel.
            passwordEncoder.matches(request.password(), DUMMY_BCRYPT_HASH);
            throw new ApiException(ApiErrorCode.INVALID_CREDENTIALS, "Invalid email or password.");
        }

        User user = maybeUser.get();
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new ApiException(ApiErrorCode.INVALID_CREDENTIALS, "Invalid email or password.");
        }

        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ApiException(ApiErrorCode.ACCESS_DENIED, "User account is not active.");
        }

        return createSession(user, ipAddress, userAgent);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public AuthSessionResult refresh(String rawRefreshToken, String ipAddress, String userAgent) {
        RefreshTokenService.RotationResult rotated =
                refreshTokenService.rotate(rawRefreshToken, ipAddress, userAgent);
        JwtTokenService.IssuedAccessToken accessToken = jwtTokenService.issueAccessToken(rotated.user());
        AuthResponse response = new AuthResponse(
                accessToken.token(),
                accessToken.expiresInSeconds(),
                UserProfileDto.from(rotated.user())
        );
        return new AuthSessionResult(response, rotated.newRefreshToken().rawToken());
    }

    @Transactional
    public void logout(String rawRefreshToken) {
        refreshTokenService.revokeOnLogout(rawRefreshToken);
    }

    @Transactional
    public void requestPasswordReset(String email, String ipAddress) {
        String normalizedEmail = email.trim().toLowerCase();
        rateLimiterService.checkForgotPasswordLimit(ipAddress, normalizedEmail);

        Optional<User> maybeUser = userRepository.findByEmailIgnoreCase(normalizedEmail);
        if (maybeUser.isEmpty() || maybeUser.get().getStatus() != UserStatus.ACTIVE) {
            // Always return uniform success to avoid account enumeration.
            return;
        }

        User user = maybeUser.get();
        Instant now = Instant.now(clock);
        passwordResetTokenRepository.consumeAllActiveForUser(user.getId(), now);

        String rawToken = tokenHashService.generateOpaqueToken();
        String tokenHash = tokenHashService.sha256Hex(rawToken);
        PasswordResetToken resetToken = new PasswordResetToken(
                UUID.randomUUID(),
                user,
                tokenHash,
                now,
                now.plus(properties.passwordReset().ttl())
        );
        passwordResetTokenRepository.save(resetToken);
        resetEmailService.sendResetLink(user.getEmail(), user.getFullName(), rawToken);
    }

    @Transactional
    public void resetPassword(ResetPasswordRequest request) {
        Instant now = Instant.now(clock);
        String tokenHash = tokenHashService.sha256Hex(request.token().trim());

        PasswordResetToken resetToken = passwordResetTokenRepository.findByTokenHashForUpdate(tokenHash)
                .orElseThrow(() -> new ApiException(ApiErrorCode.INVALID_REQUEST, "Password reset token is invalid."));

        if (resetToken.isConsumed()) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST, "Password reset token has already been used.");
        }

        if (resetToken.isExpired(now)) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST, "Password reset token has expired.");
        }

        User user = resetToken.getUser();
        user.updatePasswordHash(passwordEncoder.encode(request.newPassword()), now);
        resetToken.consume(now);
        passwordResetTokenRepository.consumeAllActiveForUser(user.getId(), now);
        refreshTokenService.revokeAllForUser(user.getId(), RefreshRevokeReason.PASSWORD_RESET);
    }

    private AuthSessionResult createSession(User user, String ipAddress, String userAgent) {
        JwtTokenService.IssuedAccessToken accessToken = jwtTokenService.issueAccessToken(user);
        RefreshTokenService.IssuedRefreshToken refreshToken =
                refreshTokenService.issueNewFamily(user, ipAddress, userAgent);
        AuthResponse response = new AuthResponse(
                accessToken.token(),
                accessToken.expiresInSeconds(),
                UserProfileDto.from(user)
        );
        return new AuthSessionResult(response, refreshToken.rawToken());
    }

    // Valid BCrypt cost-12 hash of a random string used purely for timing equalization on unknown email login.
    private static final String DUMMY_BCRYPT_HASH =
            "$2a$12$R9h/cIPz0gi.URNNX3kh2OPST9/PgBkqquzi.Ss7KIUgO2t0jWMUW";

    public record AuthSessionResult(AuthResponse response, String rawRefreshToken) {
    }
}

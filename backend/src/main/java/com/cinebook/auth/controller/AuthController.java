package com.cinebook.auth.controller;

import com.cinebook.auth.dto.AuthDtos.AuthResponse;
import com.cinebook.auth.dto.AuthDtos.ForgotPasswordRequest;
import com.cinebook.auth.dto.AuthDtos.LoginRequest;
import com.cinebook.auth.dto.AuthDtos.MessageResponse;
import com.cinebook.auth.dto.AuthDtos.RegisterRequest;
import com.cinebook.auth.dto.AuthDtos.ResetPasswordRequest;
import com.cinebook.auth.service.AuthCookieService;
import com.cinebook.auth.service.AuthService;
import com.cinebook.auth.service.AuthService.AuthSessionResult;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final AuthCookieService authCookieService;

    public AuthController(AuthService authService, AuthCookieService authCookieService) {
        this.authService = authService;
        this.authCookieService = authCookieService;
    }

    /**
     * Issues/refreshes the readable XSRF-TOKEN cookie used for double-submit CSRF protection.
     */
    @GetMapping("/csrf")
    public CsrfTokenResponse csrf(CsrfToken csrfToken) {
        return new CsrfTokenResponse(csrfToken.getHeaderName(), csrfToken.getToken());
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(
            @Valid @RequestBody RegisterRequest request,
            HttpServletRequest servletRequest
    ) {
        AuthSessionResult result = authService.register(
                request,
                extractClientIp(servletRequest),
                servletRequest.getHeader(HttpHeaders.USER_AGENT)
        );
        return buildAuthResponse(HttpStatus.CREATED, result);
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest servletRequest
    ) {
        AuthSessionResult result = authService.login(
                request,
                extractClientIp(servletRequest),
                servletRequest.getHeader(HttpHeaders.USER_AGENT)
        );
        return buildAuthResponse(HttpStatus.OK, result);
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(HttpServletRequest servletRequest) {
        String rawRefreshToken = authCookieService.extractRefreshToken(servletRequest).orElse(null);
        AuthSessionResult result = authService.refresh(
                rawRefreshToken,
                extractClientIp(servletRequest),
                servletRequest.getHeader(HttpHeaders.USER_AGENT)
        );
        return buildAuthResponse(HttpStatus.OK, result);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest servletRequest) {
        authCookieService.extractRefreshToken(servletRequest).ifPresent(authService::logout);
        ResponseCookie cleared = authCookieService.clearRefreshCookie();
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cleared.toString())
                .build();
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<MessageResponse> forgotPassword(
            @Valid @RequestBody ForgotPasswordRequest request,
            HttpServletRequest servletRequest
    ) {
        authService.requestPasswordReset(request.email(), extractClientIp(servletRequest));
        return ResponseEntity.accepted().body(new MessageResponse(
                "If an account exists for that email, a password reset link has been sent."
        ));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<MessageResponse> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        authService.resetPassword(request);
        ResponseCookie cleared = authCookieService.clearRefreshCookie();
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cleared.toString())
                .body(new MessageResponse("Password has been reset successfully. Please sign in again."));
    }

    private ResponseEntity<AuthResponse> buildAuthResponse(HttpStatus status, AuthSessionResult result) {
        ResponseCookie cookie = authCookieService.buildRefreshCookie(result.rawRefreshToken());
        return ResponseEntity.status(status)
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .body(result.response());
    }

    private String extractClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    public record CsrfTokenResponse(String headerName, String token) {
    }
}

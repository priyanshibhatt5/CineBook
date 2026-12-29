package com.cinebook.auth.service;

import com.cinebook.auth.config.SecurityProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

/**
 * Dispatches password-reset links via SMTP (Mailpit in dev).
 * Never logs raw reset tokens or email bodies.
 */
@Service
public class PasswordResetEmailService {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetEmailService.class);

    private final JavaMailSender mailSender;
    private final String mailFrom;
    private final String frontendBaseUrl;
    private final long tokenTtlMinutes;

    public PasswordResetEmailService(
            JavaMailSender mailSender,
            SecurityProperties properties,
            @Value("${app.frontend-url}") String frontendBaseUrl
    ) {
        this.mailSender = mailSender;
        this.mailFrom = properties.passwordReset().mailFrom();
        this.frontendBaseUrl = frontendBaseUrl.replaceAll("/+$", "");
        this.tokenTtlMinutes = properties.passwordReset().ttl().toMinutes();
    }

    public void sendResetLink(String recipientEmail, String fullName, String rawResetToken) {
        String resetUrl = frontendBaseUrl + "/reset-password?token=" + rawResetToken;

        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(mailFrom);
        message.setTo(recipientEmail);
        message.setSubject("Reset your CineBook password");
        message.setText("""
                Hi %s,

                We received a request to reset your CineBook password.
                Use the link below within %d minutes (single use):

                %s

                If you did not request this, you can safely ignore this email.
                """.formatted(fullName, tokenTtlMinutes, resetUrl));

        try {
            mailSender.send(message);
            log.info("Password reset email dispatched successfully.");
        } catch (Exception ex) {
            // Do not leak account existence or raw token in logs/responses.
            log.error("Failed to dispatch password reset email: {}", ex.getClass().getSimpleName());
        }
    }
}

package com.cinebook.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Explicit whitelist of editable profile fields; roles, status, email, and password
 * cannot be mass-assigned through profile update.
 */
public record UpdateProfileRequest(
        @NotBlank(message = "Full name is required")
        @Size(min = 2, max = 150, message = "Full name must be between 2 and 150 characters")
        String fullName,

        @Size(max = 25, message = "Phone number must be at most 25 characters")
        @Pattern(regexp = "^$|^[0-9+\\-() ]{7,25}$", message = "Phone number format is invalid")
        String phone
) {
}

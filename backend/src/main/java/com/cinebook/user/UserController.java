package com.cinebook.user;

import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    private final UserProfileService userProfileService;

    public UserController(UserProfileService userProfileService) {
        this.userProfileService = userProfileService;
    }

    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public UserProfileDto getMe(@AuthenticationPrincipal Jwt jwt) {
        return userProfileService.getProfile(UUID.fromString(jwt.getSubject()));
    }

    @PatchMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public UserProfileDto updateMe(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody UpdateProfileRequest request
    ) {
        return userProfileService.updateProfile(UUID.fromString(jwt.getSubject()), request);
    }
}

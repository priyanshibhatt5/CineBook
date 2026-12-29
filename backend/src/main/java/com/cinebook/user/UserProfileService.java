package com.cinebook.user;

import com.cinebook.shared.error.ApiErrorCode;
import com.cinebook.shared.error.ApiException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserProfileService {

    private final UserRepository userRepository;
    private final Clock clock;

    public UserProfileService(UserRepository userRepository, Clock clock) {
        this.userRepository = userRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public UserProfileDto getProfile(UUID userId) {
        User user = findActiveUser(userId);
        return UserProfileDto.from(user);
    }

    @Transactional
    public UserProfileDto updateProfile(UUID userId, UpdateProfileRequest request) {
        User user = findActiveUser(userId);
        String sanitizedPhone = (request.phone() == null || request.phone().isBlank())
                ? null
                : request.phone().trim();
        user.updateProfile(request.fullName().trim(), sanitizedPhone, Instant.now(clock));
        return UserProfileDto.from(user);
    }

    @Transactional(readOnly = true)
    public List<UserProfileDto> listAllUsers() {
        return userRepository.findAll().stream()
                .map(UserProfileDto::from)
                .toList();
    }

    private User findActiveUser(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND, "User not found."));
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ApiException(ApiErrorCode.ACCESS_DENIED, "User account is not active.");
        }
        return user;
    }
}

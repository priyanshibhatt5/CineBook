package com.cinebook.user;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record UserProfileDto(
        UUID id,
        String fullName,
        String email,
        String phone,
        String status,
        List<String> roles,
        Instant createdAt,
        Instant updatedAt
) {
    public static UserProfileDto from(User user) {
        List<String> roleNames = user.getRoles().stream()
                .map(Role::getName)
                .map(Enum::name)
                .sorted()
                .toList();
        return new UserProfileDto(
                user.getId(),
                user.getFullName(),
                user.getEmail(),
                user.getPhone(),
                user.getStatus().name(),
                roleNames,
                user.getCreatedAt(),
                user.getUpdatedAt()
        );
    }
}

package com.finflow.auth.dto;

import com.finflow.auth.domain.Role;
import com.finflow.auth.domain.UserEntity;
import com.finflow.auth.domain.UserStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record UserProfileResponse(
        UUID userId,
        String email,
        String fullName,
        String merchantName,
        UserStatus status,
        List<String> roles,
        Instant createdAtUtc
) {
    public static UserProfileResponse from(UserEntity user) {
        return new UserProfileResponse(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getMerchantName(),
                user.getStatus(),
                user.getRoles().stream().map(Role::name).sorted().toList(),
                user.getCreatedAtUtc()
        );
    }
}

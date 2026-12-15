package com.finflow.auth.dto;

import com.finflow.auth.domain.UserStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateUserStatusRequest(
        @NotNull(message = "Status is required")
        UserStatus status,

        @Size(max = 200)
        String reason
) {
}

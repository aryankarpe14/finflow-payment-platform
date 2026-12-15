package com.finflow.auth.dto;

import com.finflow.auth.domain.Role;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.Set;

public record UpdateUserRolesRequest(
        @NotEmpty(message = "At least one role is required")
        Set<Role> roles,

        @Size(max = 200)
        String reason
) {
}

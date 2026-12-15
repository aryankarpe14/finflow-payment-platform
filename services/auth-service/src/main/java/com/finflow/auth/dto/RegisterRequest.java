package com.finflow.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank(message = "Email is required")
        @Email(message = "Invalid email format")
        @Size(max = 255)
        String email,

        @NotBlank(message = "Password is required")
        @Pattern(
                regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z0-9\\s])\\S{12,128}$",
                message = "Password must be 12-128 chars with uppercase, lowercase, digit, special character, and no spaces"
        )
        String password,

        @NotBlank(message = "Full name is required")
        @Size(min = 2, max = 150)
        String fullName,

        String role,

        @Size(max = 150)
        String merchantName
) {
}

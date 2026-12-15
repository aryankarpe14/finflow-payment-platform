package com.finflow.auth.controller;

import com.finflow.auth.dto.AuthTokenResponse;
import com.finflow.auth.dto.LoginRequest;
import com.finflow.auth.dto.LogoutRequest;
import com.finflow.auth.dto.RefreshRequest;
import com.finflow.auth.dto.RegisterRequest;
import com.finflow.auth.dto.UserProfileResponse;
import com.finflow.auth.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    public ResponseEntity<UserProfileResponse> register(
            @Valid @RequestBody RegisterRequest request,
            HttpServletRequest httpRequest
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(authService.register(request, extractClientIp(httpRequest)));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthTokenResponse> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(authService.login(request, extractClientIp(httpRequest)));
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthTokenResponse> refresh(
            @Valid @RequestBody RefreshRequest request,
            HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(authService.refresh(request, extractClientIp(httpRequest)));
    }

    @PostMapping("/logout")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Void> logout(
            @AuthenticationPrincipal Jwt jwt,
            @RequestBody(required = false) LogoutRequest request,
            HttpServletRequest httpRequest
    ) {
        String refreshToken = request != null ? request.refreshToken() : null;
        authService.logout(jwt, refreshToken, extractClientIp(httpRequest));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<UserProfileResponse> me(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(authService.getProfile(UUID.fromString(jwt.getSubject())));
    }

    @GetMapping("/merchant/profile")
    @PreAuthorize("hasRole('MERCHANT')")
    public ResponseEntity<Map<String, Object>> merchantProfile(@AuthenticationPrincipal Jwt jwt) {
        UserProfileResponse profile = authService.getProfile(UUID.fromString(jwt.getSubject()));
        return ResponseEntity.ok(Map.of(
                "userId", profile.userId(),
                "email", profile.email(),
                "merchantName", profile.merchantName() != null ? profile.merchantName() : profile.fullName(),
                "status", profile.status()
        ));
    }

    private String extractClientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return xff.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}

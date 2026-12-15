package com.finflow.auth.service;

import com.finflow.auth.domain.AuthAuditLogEntity;
import com.finflow.auth.domain.RefreshTokenEntity;
import com.finflow.auth.domain.Role;
import com.finflow.auth.domain.UserEntity;
import com.finflow.auth.domain.UserStatus;
import com.finflow.auth.dto.AuthTokenResponse;
import com.finflow.auth.dto.LoginRequest;
import com.finflow.auth.dto.RefreshRequest;
import com.finflow.auth.dto.RegisterRequest;
import com.finflow.auth.dto.UserProfileResponse;
import com.finflow.auth.repository.AuthAuditLogRepository;
import com.finflow.auth.repository.RefreshTokenRepository;
import com.finflow.auth.repository.UserRepository;
import com.finflow.common.error.ErrorCode;
import com.finflow.common.error.FinFlowException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final AuthAuditLogRepository auditLogRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;
    private final TokenRevocationService tokenRevocationService;
    private final long refreshExpirationSeconds;
    private final int maxFailedAttempts;
    private final long lockDurationMinutes;
    private final int loginRateLimitPerMinute;

    public AuthService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            AuthAuditLogRepository auditLogRepository,
            PasswordEncoder passwordEncoder,
            JwtTokenService jwtTokenService,
            TokenRevocationService tokenRevocationService,
            @Value("${finflow.security.jwt.refresh-expiration-seconds:604800}") long refreshExpirationSeconds,
            @Value("${finflow.security.bruteforce.max-failed-attempts:5}") int maxFailedAttempts,
            @Value("${finflow.security.bruteforce.lock-duration-minutes:15}") long lockDurationMinutes,
            @Value("${finflow.security.ratelimit.login-max-per-minute:20}") int loginRateLimitPerMinute
    ) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.auditLogRepository = auditLogRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
        this.tokenRevocationService = tokenRevocationService;
        this.refreshExpirationSeconds = refreshExpirationSeconds;
        this.maxFailedAttempts = maxFailedAttempts;
        this.lockDurationMinutes = lockDurationMinutes;
        this.loginRateLimitPerMinute = loginRateLimitPerMinute;
    }

    @Transactional
    public UserProfileResponse register(RegisterRequest request, String clientIp) {
        String normalizedEmail = request.email().trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new FinFlowException(409, ErrorCode.EMAIL_ALREADY_EXISTS, "Email is already registered");
        }

        Role requestedRole = Role.fromInput(request.role());
        if (requestedRole != Role.ROLE_CUSTOMER && requestedRole != Role.ROLE_MERCHANT) {
            throw new FinFlowException(403, ErrorCode.ACCESS_DENIED,
                    "Self-registration is restricted to CUSTOMER or MERCHANT roles");
        }

        String merchantName = null;
        if (requestedRole == Role.ROLE_MERCHANT) {
            if (request.merchantName() == null || request.merchantName().isBlank()) {
                throw new FinFlowException(400, ErrorCode.VALIDATION_ERROR,
                        "merchantName is required when registering as MERCHANT");
            }
            merchantName = request.merchantName().trim();
        }

        Instant now = Instant.now();
        UserEntity user = new UserEntity(
                UUID.randomUUID(),
                normalizedEmail,
                passwordEncoder.encode(request.password()),
                request.fullName().trim(),
                merchantName,
                Set.of(requestedRole),
                now
        );
        userRepository.save(user);
        recordAudit(user.getId(), "REGISTER", clientIp, "SUCCESS", "role=" + requestedRole.name(), now);
        return UserProfileResponse.from(user);
    }

    @Transactional(noRollbackFor = FinFlowException.class)
    public AuthTokenResponse login(LoginRequest request, String clientIp) {
        String ipHash = tokenRevocationService.sha256Hex(clientIp != null ? clientIp : "unknown");
        if (!tokenRevocationService.allowLoginAttemptFromIp(ipHash, loginRateLimitPerMinute)) {
            throw new FinFlowException(429, ErrorCode.RATE_LIMIT_EXCEEDED,
                    "Too many login attempts. Please wait and retry.");
        }

        Instant now = Instant.now();
        String normalizedEmail = request.email().trim().toLowerCase();
        UserEntity user = userRepository.findByEmailIgnoreCase(normalizedEmail).orElse(null);
        if (user == null) {
            recordAudit(null, "LOGIN", clientIp, "FAILURE", "unknown_account", now);
            throw new FinFlowException(401, ErrorCode.INVALID_CREDENTIALS, "Invalid email or password");
        }

        if (user.getStatus() == UserStatus.DISABLED) {
            recordAudit(user.getId(), "LOGIN", clientIp, "FAILURE", "account_disabled", now);
            throw new FinFlowException(403, ErrorCode.ACCOUNT_DISABLED, "Account is disabled");
        }

        if (user.getStatus() == UserStatus.LOCKED) {
            if (user.getLockedUntilUtc() != null && user.getLockedUntilUtc().isAfter(now)) {
                recordAudit(user.getId(), "LOGIN", clientIp, "FAILURE", "account_locked", now);
                throw new FinFlowException(423, ErrorCode.ACCOUNT_LOCKED,
                        "Account is temporarily locked due to repeated failed login attempts");
            }
            if (user.getLockedUntilUtc() == null) {
                recordAudit(user.getId(), "LOGIN", clientIp, "FAILURE", "admin_locked", now);
                throw new FinFlowException(423, ErrorCode.ACCOUNT_LOCKED, "Account is locked");
            }
        }

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            user.recordFailedLogin(maxFailedAttempts, now.plus(lockDurationMinutes, ChronoUnit.MINUTES), now);
            userRepository.save(user);
            String detail = user.getStatus() == UserStatus.LOCKED ? "account_locked_threshold" : "bad_password";
            recordAudit(user.getId(), "LOGIN", clientIp, "FAILURE", detail, now);
            if (user.getStatus() == UserStatus.LOCKED) {
                throw new FinFlowException(423, ErrorCode.ACCOUNT_LOCKED,
                        "Account locked due to too many failed login attempts");
            }
            throw new FinFlowException(401, ErrorCode.INVALID_CREDENTIALS, "Invalid email or password");
        }

        user.recordSuccessfulLogin(now);
        userRepository.save(user);

        String accessToken = jwtTokenService.issueAccessToken(user, now);
        String rawRefreshToken = issueRefreshToken(user.getId(), UUID.randomUUID(), now);
        recordAudit(user.getId(), "LOGIN", clientIp, "SUCCESS", "issued_tokens", now);

        return new AuthTokenResponse(
                accessToken,
                rawRefreshToken,
                "Bearer",
                jwtTokenService.getAccessExpirationSeconds(),
                UserProfileResponse.from(user)
        );
    }

    @Transactional(noRollbackFor = FinFlowException.class)
    public AuthTokenResponse refresh(RefreshRequest request, String clientIp) {
        Instant now = Instant.now();
        String tokenHash = tokenRevocationService.sha256Hex(request.refreshToken());
        RefreshTokenEntity existing = refreshTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new FinFlowException(401, ErrorCode.INVALID_TOKEN, "Invalid refresh token"));

        if (existing.getRevokedAtUtc() != null) {
            refreshTokenRepository.revokeFamily(existing.getFamilyId(), now);
            recordAudit(existing.getUserId(), "REFRESH_REUSE_DETECTED", clientIp, "FAILURE",
                    "family_revoked=" + existing.getFamilyId(), now);
            throw new FinFlowException(401, ErrorCode.TOKEN_REVOKED,
                    "Refresh token reuse detected; session family revoked");
        }

        if (existing.getExpiresAtUtc().isBefore(now)) {
            existing.revoke(now, null);
            refreshTokenRepository.save(existing);
            recordAudit(existing.getUserId(), "REFRESH", clientIp, "FAILURE", "expired", now);
            throw new FinFlowException(401, ErrorCode.TOKEN_EXPIRED, "Refresh token expired");
        }

        UserEntity user = userRepository.findById(existing.getUserId())
                .orElseThrow(() -> new FinFlowException(401, ErrorCode.INVALID_TOKEN, "User not found"));

        if (user.getStatus() != UserStatus.ACTIVE) {
            refreshTokenRepository.revokeFamily(existing.getFamilyId(), now);
            throw new FinFlowException(403, ErrorCode.ACCESS_DENIED, "User account is not active");
        }

        String newRawRefresh = tokenRevocationService.generateOpaqueToken();
        UUID newTokenId = UUID.randomUUID();
        RefreshTokenEntity replacement = new RefreshTokenEntity(
                newTokenId,
                user.getId(),
                existing.getFamilyId(),
                tokenRevocationService.sha256Hex(newRawRefresh),
                now.plusSeconds(refreshExpirationSeconds),
                now
        );
        refreshTokenRepository.save(replacement);
        existing.revoke(now, newTokenId);
        refreshTokenRepository.save(existing);

        String accessToken = jwtTokenService.issueAccessToken(user, now);
        recordAudit(user.getId(), "REFRESH", clientIp, "SUCCESS", "rotated", now);

        return new AuthTokenResponse(
                accessToken,
                newRawRefresh,
                "Bearer",
                jwtTokenService.getAccessExpirationSeconds(),
                UserProfileResponse.from(user)
        );
    }

    @Transactional
    public void logout(Jwt jwt, String rawRefreshToken, String clientIp) {
        Instant now = Instant.now();
        UUID userId = UUID.fromString(jwt.getSubject());
        long remainingTtl = jwt.getExpiresAt() != null
                ? Math.max(1L, jwt.getExpiresAt().getEpochSecond() - now.getEpochSecond())
                : jwtTokenService.getAccessExpirationSeconds();
        tokenRevocationService.revokeAccessJti(jwt.getId(), remainingTtl);

        if (rawRefreshToken != null && !rawRefreshToken.isBlank()) {
            String hash = tokenRevocationService.sha256Hex(rawRefreshToken);
            refreshTokenRepository.findByTokenHash(hash).ifPresent(token -> {
                if (token.getUserId().equals(userId)) {
                    refreshTokenRepository.revokeFamily(token.getFamilyId(), now);
                }
            });
        }
        recordAudit(userId, "LOGOUT", clientIp, "SUCCESS", "jti_revoked", now);
    }

    @Transactional(readOnly = true)
    public UserProfileResponse getProfile(UUID userId) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new FinFlowException(404, ErrorCode.ACCESS_DENIED, "User profile not found"));
        return UserProfileResponse.from(user);
    }

    private String issueRefreshToken(UUID userId, UUID familyId, Instant now) {
        String raw = tokenRevocationService.generateOpaqueToken();
        RefreshTokenEntity entity = new RefreshTokenEntity(
                UUID.randomUUID(),
                userId,
                familyId,
                tokenRevocationService.sha256Hex(raw),
                now.plusSeconds(refreshExpirationSeconds),
                now
        );
        refreshTokenRepository.save(entity);
        return raw;
    }

    private void recordAudit(UUID userId, String action, String clientIp, String outcome, String details, Instant now) {
        String ipHash = clientIp != null ? tokenRevocationService.sha256Hex(clientIp).substring(0, 16) : "unknown";
        auditLogRepository.save(new AuthAuditLogEntity(
                UUID.randomUUID(), userId, action, ipHash, outcome, details, now));
    }
}

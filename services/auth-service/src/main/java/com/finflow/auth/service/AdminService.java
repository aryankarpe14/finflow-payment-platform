package com.finflow.auth.service;

import com.finflow.auth.domain.AuthAuditLogEntity;
import com.finflow.auth.domain.UserEntity;
import com.finflow.auth.domain.UserStatus;
import com.finflow.auth.dto.AdminStatsResponse;
import com.finflow.auth.dto.AuthAuditLogResponse;
import com.finflow.auth.dto.UpdateUserRolesRequest;
import com.finflow.auth.dto.UpdateUserStatusRequest;
import com.finflow.auth.dto.UserProfileResponse;
import com.finflow.auth.repository.AuthAuditLogRepository;
import com.finflow.auth.repository.RefreshTokenRepository;
import com.finflow.auth.repository.UserRepository;
import com.finflow.common.error.ErrorCode;
import com.finflow.common.error.FinFlowException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
public class AdminService {

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final AuthAuditLogRepository auditLogRepository;

    public AdminService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            AuthAuditLogRepository auditLogRepository
    ) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional(readOnly = true)
    public Page<UserProfileResponse> listUsers(int page, int size) {
        int clampedSize = Math.min(Math.max(size, 1), 100);
        return userRepository.findAll(PageRequest.of(Math.max(page, 0), clampedSize))
                .map(UserProfileResponse::from);
    }

    @Transactional
    public UserProfileResponse updateStatus(UUID targetUserId, UpdateUserStatusRequest request, UUID actorAdminId) {
        Instant now = Instant.now();
        UserEntity user = userRepository.findById(targetUserId)
                .orElseThrow(() -> new FinFlowException(404, ErrorCode.ACCESS_DENIED, "Target user not found"));
        user.setStatus(request.status(), now);
        userRepository.save(user);

        if (request.status() != UserStatus.ACTIVE) {
            refreshTokenRepository.revokeAllForUser(targetUserId, now);
        }

        auditLogRepository.save(new AuthAuditLogEntity(
                UUID.randomUUID(),
                targetUserId,
                "ADMIN_STATUS_CHANGE",
                "admin:" + actorAdminId,
                "SUCCESS",
                "status=" + request.status().name(),
                now
        ));
        return UserProfileResponse.from(user);
    }

    @Transactional
    public UserProfileResponse updateRoles(UUID targetUserId, UpdateUserRolesRequest request, UUID actorAdminId) {
        Instant now = Instant.now();
        UserEntity user = userRepository.findById(targetUserId)
                .orElseThrow(() -> new FinFlowException(404, ErrorCode.ACCESS_DENIED, "Target user not found"));
        user.replaceRoles(request.roles(), now);
        userRepository.save(user);

        auditLogRepository.save(new AuthAuditLogEntity(
                UUID.randomUUID(),
                targetUserId,
                "ADMIN_ROLES_CHANGE",
                "admin:" + actorAdminId,
                "SUCCESS",
                "roles_updated",
                now
        ));
        return UserProfileResponse.from(user);
    }

    @Transactional(readOnly = true)
    public Page<AuthAuditLogResponse> listAuditLogs(int page, int size) {
        int clampedSize = Math.min(Math.max(size, 1), 100);
        return auditLogRepository.findAllByOrderByOccurredAtUtcDesc(PageRequest.of(Math.max(page, 0), clampedSize))
                .map(AuthAuditLogResponse::from);
    }

    @Transactional(readOnly = true)
    public AdminStatsResponse getStats() {
        return new AdminStatsResponse(
                userRepository.count(),
                userRepository.countByStatus(UserStatus.ACTIVE),
                userRepository.countByStatus(UserStatus.LOCKED),
                userRepository.countByStatus(UserStatus.DISABLED),
                auditLogRepository.count()
        );
    }
}

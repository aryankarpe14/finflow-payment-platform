package com.finflow.auth.dto;

import com.finflow.auth.domain.AuthAuditLogEntity;

import java.time.Instant;
import java.util.UUID;

public record AuthAuditLogResponse(
        UUID id,
        UUID userId,
        String action,
        String outcome,
        String details,
        Instant occurredAtUtc
) {
    public static AuthAuditLogResponse from(AuthAuditLogEntity log) {
        return new AuthAuditLogResponse(
                log.getId(),
                log.getUserId(),
                log.getAction(),
                log.getOutcome(),
                log.getDetails(),
                log.getOccurredAtUtc()
        );
    }
}

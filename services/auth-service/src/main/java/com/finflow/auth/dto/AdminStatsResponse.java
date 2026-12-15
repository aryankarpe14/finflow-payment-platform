package com.finflow.auth.dto;

public record AdminStatsResponse(
        long totalUsers,
        long activeUsers,
        long lockedUsers,
        long disabledUsers,
        long totalAuditEvents
) {
}

package com.finflow.auth.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "auth_audit_logs")
public class AuthAuditLogEntity {

    @Id
    private UUID id;

    @Column(name = "user_id")
    private UUID userId;

    @Column(nullable = false, length = 64)
    private String action;

    @Column(name = "ip_address", length = 64)
    private String ipAddress;

    @Column(nullable = false, length = 32)
    private String outcome;

    @Column(length = 255)
    private String details;

    @Column(name = "occurred_at_utc", nullable = false)
    private Instant occurredAtUtc;

    protected AuthAuditLogEntity() {
    }

    public AuthAuditLogEntity(
            UUID id,
            UUID userId,
            String action,
            String ipAddress,
            String outcome,
            String details,
            Instant occurredAtUtc
    ) {
        this.id = id;
        this.userId = userId;
        this.action = action;
        this.ipAddress = ipAddress;
        this.outcome = outcome;
        this.details = details;
        this.occurredAtUtc = occurredAtUtc;
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public String getAction() { return action; }
    public String getIpAddress() { return ipAddress; }
    public String getOutcome() { return outcome; }
    public String getDetails() { return details; }
    public Instant getOccurredAtUtc() { return occurredAtUtc; }
}

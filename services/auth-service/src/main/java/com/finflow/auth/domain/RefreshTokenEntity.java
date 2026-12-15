package com.finflow.auth.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "refresh_tokens")
public class RefreshTokenEntity {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "family_id", nullable = false)
    private UUID familyId;

    @Column(name = "token_hash", nullable = false, unique = true, length = 64)
    private String tokenHash;

    @Column(name = "expires_at_utc", nullable = false)
    private Instant expiresAtUtc;

    @Column(name = "revoked_at_utc")
    private Instant revokedAtUtc;

    @Column(name = "replaced_by_token_id")
    private UUID replacedByTokenId;

    @Column(name = "created_at_utc", nullable = false)
    private Instant createdAtUtc;

    protected RefreshTokenEntity() {
    }

    public RefreshTokenEntity(
            UUID id,
            UUID userId,
            UUID familyId,
            String tokenHash,
            Instant expiresAtUtc,
            Instant createdAtUtc
    ) {
        this.id = id;
        this.userId = userId;
        this.familyId = familyId;
        this.tokenHash = tokenHash;
        this.expiresAtUtc = expiresAtUtc;
        this.createdAtUtc = createdAtUtc;
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public UUID getFamilyId() { return familyId; }
    public String getTokenHash() { return tokenHash; }
    public Instant getExpiresAtUtc() { return expiresAtUtc; }
    public Instant getRevokedAtUtc() { return revokedAtUtc; }
    public UUID getReplacedByTokenId() { return replacedByTokenId; }
    public Instant getCreatedAtUtc() { return createdAtUtc; }

    public void revoke(Instant now, UUID replacedByTokenId) {
        this.revokedAtUtc = now;
        this.replacedByTokenId = replacedByTokenId;
    }
}

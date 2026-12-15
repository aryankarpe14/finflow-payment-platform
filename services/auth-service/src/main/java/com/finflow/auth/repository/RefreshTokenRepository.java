package com.finflow.auth.repository;

import com.finflow.auth.domain.RefreshTokenEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenRepository extends JpaRepository<RefreshTokenEntity, UUID> {

    Optional<RefreshTokenEntity> findByTokenHash(String tokenHash);

    @Modifying
    @Query("UPDATE RefreshTokenEntity r SET r.revokedAtUtc = :now WHERE r.familyId = :familyId AND r.revokedAtUtc IS NULL")
    int revokeFamily(UUID familyId, Instant now);

    @Modifying
    @Query("UPDATE RefreshTokenEntity r SET r.revokedAtUtc = :now WHERE r.userId = :userId AND r.revokedAtUtc IS NULL")
    int revokeAllForUser(UUID userId, Instant now);
}

package com.finflow.auth.repository;

import com.finflow.auth.domain.AuthAuditLogEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface AuthAuditLogRepository extends JpaRepository<AuthAuditLogEntity, UUID> {

    Page<AuthAuditLogEntity> findAllByOrderByOccurredAtUtcDesc(Pageable pageable);
}

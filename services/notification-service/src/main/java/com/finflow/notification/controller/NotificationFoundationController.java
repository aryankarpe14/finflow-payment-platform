package com.finflow.notification.controller;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/notifications")
@PreAuthorize("isAuthenticated()")
public class NotificationFoundationController {

    private final JdbcTemplate jdbcTemplate;

    public NotificationFoundationController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping
    public Map<String, Object> listNotifications(@AuthenticationPrincipal Jwt jwt) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, payment_id, channel, event_type, subject, status, created_at_utc " +
                        "FROM notifications WHERE recipient_user_id = ?::uuid ORDER BY created_at_utc DESC LIMIT 20",
                jwt.getSubject()
        );
        return Map.of("content", rows, "page", 0, "size", 20, "totalElements", rows.size());
    }
}

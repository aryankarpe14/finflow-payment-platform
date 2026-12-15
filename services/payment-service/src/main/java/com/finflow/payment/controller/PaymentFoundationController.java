package com.finflow.payment.controller;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/payments")
public class PaymentFoundationController {

    private final JdbcTemplate jdbcTemplate;

    public PaymentFoundationController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('CUSTOMER', 'MERCHANT', 'ADMIN', 'FRAUD_ANALYST')")
    public Map<String, Object> listPayments(@AuthenticationPrincipal Jwt jwt, Authentication auth) {
        boolean platformWide = auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()) || "ROLE_FRAUD_ANALYST".equals(a.getAuthority()));
        List<Map<String, Object>> rows = platformWide
                ? jdbcTemplate.queryForList(
                        "SELECT id, payer_user_id, amount, currency, status, created_at_utc " +
                                "FROM payments ORDER BY created_at_utc DESC LIMIT 20")
                : jdbcTemplate.queryForList(
                        "SELECT id, payer_user_id, amount, currency, status, created_at_utc " +
                                "FROM payments WHERE payer_user_id = ?::uuid ORDER BY created_at_utc DESC LIMIT 20",
                        jwt.getSubject());
        return Map.of("content", rows, "page", 0, "size", 20, "totalElements", rows.size());
    }
}

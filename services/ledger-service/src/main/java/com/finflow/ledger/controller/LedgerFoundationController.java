package com.finflow.ledger.controller;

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
@RequestMapping("/api/v1/ledger")
public class LedgerFoundationController {

    private final JdbcTemplate jdbcTemplate;

    public LedgerFoundationController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping("/accounts")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'MERCHANT', 'ADMIN', 'FRAUD_ANALYST')")
    public List<Map<String, Object>> listAccounts(@AuthenticationPrincipal Jwt jwt, Authentication auth) {
        boolean admin = auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        if (admin) {
            return jdbcTemplate.queryForList(
                    "SELECT id, owner_user_id, account_code, account_type, currency, posted_balance, held_balance, status " +
                            "FROM ledger_accounts ORDER BY created_at_utc DESC LIMIT 50");
        }
        return jdbcTemplate.queryForList(
                "SELECT id, owner_user_id, account_code, account_type, currency, posted_balance, held_balance, status " +
                        "FROM ledger_accounts WHERE owner_user_id = ?::uuid ORDER BY created_at_utc DESC",
                jwt.getSubject()
        );
    }
}

package com.finflow.fraud.controller;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/fraud")
@PreAuthorize("hasAnyRole('ADMIN', 'FRAUD_ANALYST')")
public class FraudFoundationController {

    private final JdbcTemplate jdbcTemplate;

    public FraudFoundationController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping("/evaluations")
    public List<Map<String, Object>> listEvaluations() {
        return jdbcTemplate.queryForList(
                "SELECT id, payment_id, risk_score, decision, model_version, evaluated_at_utc " +
                        "FROM fraud_evaluations ORDER BY evaluated_at_utc DESC LIMIT 20"
        );
    }
}

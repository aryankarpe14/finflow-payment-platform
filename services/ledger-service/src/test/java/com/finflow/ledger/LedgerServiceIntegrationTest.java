package com.finflow.ledger;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class LedgerServiceIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("ledger_db")
            .withUsername("finflow_ledger")
            .withPassword("test_pass");

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer("apache/kafka-native:3.8.0");

    @TestConfiguration
    static class TestSecurityConfig {
        @Bean
        @Primary
        JwtDecoder testJwtDecoder() {
            return token -> Jwt.withTokenValue(token)
                    .header("alg", "none")
                    .subject(UUID.randomUUID().toString())
                    .build();
        }
    }

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    TransactionTemplate transactionTemplate;

    @Autowired
    KafkaTemplate<String, Object> kafkaTemplate;

    @Test
    void flywayAppliesSystemAccountsAndHealthReadinessRespondsUp() {
        Integer systemAccounts = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ledger_accounts WHERE owner_user_id IS NULL", Integer.class);
        assertEquals(10, systemAccounts);

        RestClient client = RestClient.create("http://localhost:" + port);
        var health = client.get().uri("/actuator/health/readiness").retrieve().toEntity(Map.class);
        assertEquals(200, health.getStatusCode().value());
        assertEquals("UP", health.getBody().get("status"));
    }

    @Test
    void enforcesBalancedDoubleEntryAndImmutabilityAtDatabaseLevel() {
        UUID txBad = UUID.randomUUID();
        assertThrows(DataAccessException.class, () -> transactionTemplate.executeWithoutResult(status -> {
            jdbcTemplate.update(
                    "INSERT INTO ledger_transactions (id, transaction_type, idempotency_key, description, currency, total_amount) " +
                            "VALUES (?::uuid, 'DEPOSIT', ?, 'Unbalanced test', 'USD', 100.0000)",
                    txBad.toString(), "bad-" + txBad);
            jdbcTemplate.update(
                    "INSERT INTO journal_entries (id, transaction_id, account_id, entry_type, amount, currency, balance_after) " +
                            "VALUES (?::uuid, ?::uuid, '00000000-0000-0000-0001-000000000001'::uuid, 'DEBIT', 100.0000, 'USD', -100.0000)",
                    UUID.randomUUID().toString(), txBad.toString());
        }));

        UUID txGood = UUID.randomUUID();
        UUID entryId = UUID.randomUUID();
        transactionTemplate.executeWithoutResult(status -> {
            jdbcTemplate.update(
                    "INSERT INTO ledger_transactions (id, transaction_type, idempotency_key, description, currency, total_amount) " +
                            "VALUES (?::uuid, 'DEPOSIT', ?, 'Balanced test', 'USD', 50.0000)",
                    txGood.toString(), "good-" + txGood);
            jdbcTemplate.update(
                    "INSERT INTO journal_entries (id, transaction_id, account_id, entry_type, amount, currency, balance_after) " +
                            "VALUES (?::uuid, ?::uuid, '00000000-0000-0000-0001-000000000001'::uuid, 'DEBIT', 50.0000, 'USD', -50.0000)",
                    entryId.toString(), txGood.toString());
            jdbcTemplate.update(
                    "INSERT INTO journal_entries (id, transaction_id, account_id, entry_type, amount, currency, balance_after) " +
                            "VALUES (?::uuid, ?::uuid, '00000000-0000-0000-0002-000000000001'::uuid, 'CREDIT', 50.0000, 'USD', 50.0000)",
                    UUID.randomUUID().toString(), txGood.toString());
        });

        assertThrows(DataAccessException.class, () ->
                jdbcTemplate.update("DELETE FROM journal_entries WHERE id = ?::uuid", entryId.toString()));
        assertNotNull(kafkaTemplate);
    }
}

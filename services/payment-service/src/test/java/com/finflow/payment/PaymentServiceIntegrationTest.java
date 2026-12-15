package com.finflow.payment;

import com.finflow.common.tracing.TracingConstants;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class PaymentServiceIntegrationTest {

    private static final UUID USER_A = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    private static final UUID USER_B = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("payment_db")
            .withUsername("finflow_payment")
            .withPassword("test_pass");

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer("apache/kafka-native:3.8.0");

    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void registerRedis(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
    }

    @TestConfiguration
    static class TestSecurityConfig {
        @Bean
        @Primary
        JwtDecoder testJwtDecoder() {
            return token -> switch (token) {
                case "userA" -> Jwt.withTokenValue(token).header("alg", "none")
                        .subject(USER_A.toString()).claim("roles", List.of("ROLE_CUSTOMER")).build();
                case "userB" -> Jwt.withTokenValue(token).header("alg", "none")
                        .subject(USER_B.toString()).claim("roles", List.of("ROLE_CUSTOMER")).build();
                case "analyst" -> Jwt.withTokenValue(token).header("alg", "none")
                        .subject(UUID.randomUUID().toString()).claim("roles", List.of("ROLE_FRAUD_ANALYST")).build();
                default -> Jwt.withTokenValue(token).header("alg", "none")
                        .subject(UUID.randomUUID().toString()).claim("roles", List.of("ROLE_ADMIN")).build();
            };
        }
    }

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    StringRedisTemplate redisTemplate;

    @Autowired
    KafkaTemplate<String, Object> kafkaTemplate;

    @Test
    void flywayAppliesTablesRedisAndKafkaConnectAndUserDataIsolationEnforced() {
        List<String> tables = jdbcTemplate.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'",
                String.class);
        assertTrue(tables.containsAll(List.of(
                "payments", "payment_status_history", "payment_refunds",
                "idempotency_records", "outbox_events", "processed_events")));

        redisTemplate.opsForValue().set("pay:ping", "pong", Duration.ofSeconds(15));
        assertEquals("pong", redisTemplate.opsForValue().get("pay:ping"));
        assertNotNull(kafkaTemplate);

        // Seed one payment belonging to USER_A
        UUID pId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO payments (id, payer_user_id, source_account_id, payee_account_id, amount, currency, status, idempotency_key) " +
                        "VALUES (?::uuid, ?::uuid, ?::uuid, ?::uuid, 100.0000, 'USD', 'INITIATED', ?)",
                pId.toString(), USER_A.toString(), UUID.randomUUID().toString(), UUID.randomUUID().toString(), "k-" + pId);

        RestClient client = RestClient.create("http://localhost:" + port);
        var health = client.get().uri("/actuator/health/readiness").retrieve().toEntity(Map.class);
        assertEquals(200, health.getStatusCode().value());
        assertEquals("UP", health.getBody().get("status"));

        HttpClientErrorException.Unauthorized ex = assertThrows(
                HttpClientErrorException.Unauthorized.class,
                () -> client.get()
                        .uri("/api/v1/payments")
                        .header(TracingConstants.CORRELATION_ID_HEADER, "corr-pay-1")
                        .retrieve()
                        .toBodilessEntity());
        assertEquals("corr-pay-1", ex.getResponseHeaders().getFirst(TracingConstants.CORRELATION_ID_HEADER));

        // USER_B cannot see USER_A's payment
        var userBPayments = client.get().uri("/api/v1/payments")
                .header("Authorization", "Bearer userB")
                .retrieve().body(Map.class);
        assertEquals(0, ((Number) userBPayments.get("totalElements")).intValue());

        // USER_A sees own payment
        var userAPayments = client.get().uri("/api/v1/payments")
                .header("Authorization", "Bearer userA")
                .retrieve().body(Map.class);
        assertEquals(1, ((Number) userAPayments.get("totalElements")).intValue());

        // FRAUD_ANALYST sees platform-wide payments
        var analystPayments = client.get().uri("/api/v1/payments")
                .header("Authorization", "Bearer analyst")
                .retrieve().body(Map.class);
        assertEquals(1, ((Number) analystPayments.get("totalElements")).intValue());
    }
}

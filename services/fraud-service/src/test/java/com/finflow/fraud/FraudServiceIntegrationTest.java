package com.finflow.fraud;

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
class FraudServiceIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("fraud_db")
            .withUsername("finflow_fraud")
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
            return token -> Jwt.withTokenValue(token)
                    .header("alg", "none")
                    .subject(UUID.randomUUID().toString())
                    .claim("roles", "analyst".equals(token) ? List.of("ROLE_FRAUD_ANALYST") : List.of("ROLE_CUSTOMER"))
                    .build();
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
    void flywayAppliesTablesRbacEnforcedAndHealthRespondsUp() {
        List<String> tables = jdbcTemplate.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'",
                String.class);
        assertTrue(tables.containsAll(List.of("fraud_evaluations", "fraud_rule_hits", "outbox_events", "processed_events")));

        redisTemplate.opsForValue().set("fraud:vel:test", "1", Duration.ofSeconds(20));
        assertEquals("1", redisTemplate.opsForValue().get("fraud:vel:test"));
        assertNotNull(kafkaTemplate);

        RestClient client = RestClient.create("http://localhost:" + port);
        var health = client.get().uri("/actuator/health/readiness").retrieve().toEntity(Map.class);
        assertEquals(200, health.getStatusCode().value());
        assertEquals("UP", health.getBody().get("status"));

        assertThrows(HttpClientErrorException.Forbidden.class, () ->
                client.get().uri("/api/v1/fraud/evaluations")
                        .header("Authorization", "Bearer user")
                        .retrieve()
                        .toBodilessEntity());

        var evals = client.get().uri("/api/v1/fraud/evaluations")
                .header("Authorization", "Bearer analyst")
                .retrieve()
                .toEntity(List.class);
        assertEquals(200, evals.getStatusCode().value());
    }
}

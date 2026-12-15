package com.finflow.auth;

import com.finflow.common.tracing.TracingConstants;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class AuthServiceIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("auth_db")
            .withUsername("finflow_auth")
            .withPassword("test_pass");

    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void registerRedisProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
    }

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    StringRedisTemplate redisTemplate;

    @Test
    void contextStartsFlywayAppliesAndHealthReadinessRespondsUp() {
        List<String> tables = jdbcTemplate.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'",
                String.class
        );
        assertTrue(tables.containsAll(List.of("users", "user_roles", "refresh_tokens", "auth_audit_logs")));

        RestClient client = RestClient.create("http://localhost:" + port);
        var health = client.get().uri("/actuator/health/readiness").retrieve().toEntity(Map.class);
        assertEquals(200, health.getStatusCode().value());
        assertEquals("UP", health.getBody().get("status"));

        var jwks = client.get().uri("/.well-known/jwks.json").retrieve().toEntity(Map.class);
        assertEquals(200, jwks.getStatusCode().value());
        assertNotNull(jwks.getBody().get("keys"));
    }

    @Test
    void redisTtlWorksAndUnauthenticatedRequestReturnsStandardizedErrorWithCorrelationId() {
        redisTemplate.opsForValue().set("test:key", "ok", Duration.ofSeconds(30));
        assertEquals("ok", redisTemplate.opsForValue().get("test:key"));

        RestClient client = RestClient.create("http://localhost:" + port);
        HttpClientErrorException.Unauthorized ex = assertThrows(
                HttpClientErrorException.Unauthorized.class,
                () -> client.get()
                        .uri("/api/v1/auth/me")
                        .header(TracingConstants.CORRELATION_ID_HEADER, "corr-auth-test-1")
                        .retrieve()
                        .toBodilessEntity()
        );
        assertEquals("corr-auth-test-1", ex.getResponseHeaders().getFirst(TracingConstants.CORRELATION_ID_HEADER));
        assertTrue(ex.getResponseBodyAsString().contains("INVALID_TOKEN"));
    }
}

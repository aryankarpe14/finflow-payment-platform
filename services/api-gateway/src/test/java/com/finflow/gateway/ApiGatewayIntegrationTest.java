package com.finflow.gateway;

import com.finflow.common.tracing.TracingConstants;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class ApiGatewayIntegrationTest {

    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379);

    static KeyPair keyPair;
    static HttpServer mockBackend;

    @BeforeAll
    static void startBackendAndKeys() throws Exception {
        KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        keyPair = gen.generateKeyPair();

        mockBackend = HttpServer.create(new InetSocketAddress(0), 0);
        mockBackend.createContext("/api/v1/payments", exchange -> {
            String corr = exchange.getRequestHeaders().getFirst(TracingConstants.CORRELATION_ID_HEADER);
            byte[] body = ("{\"routed\":true,\"correlationId\":\"" + corr + "\"}").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        mockBackend.start();
    }

    @AfterAll
    static void stopBackend() {
        if (mockBackend != null) {
            mockBackend.stop(0);
        }
    }

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
        registry.add("PAYMENT_SERVICE_URL", () -> "http://localhost:" + mockBackend.getAddress().getPort());
    }

    @TestConfiguration
    static class TestJwtConfig {
        @Bean
        @Primary
        ReactiveJwtDecoder testReactiveJwtDecoder() {
            return NimbusReactiveJwtDecoder.withPublicKey((RSAPublicKey) keyPair.getPublic()).build();
        }
    }

    @LocalServerPort
    int port;

    @Autowired
    ReactiveStringRedisTemplate redisTemplate;

    @Test
    void readinessRespondsUpAndUnauthorizedRequestsReturnStandardizedError() {
        RestClient client = RestClient.create("http://localhost:" + port);
        var health = client.get().uri("/actuator/health/readiness").retrieve().toEntity(Map.class);
        assertEquals(200, health.getStatusCode().value());
        assertEquals("UP", health.getBody().get("status"));

        HttpClientErrorException.Unauthorized ex = assertThrows(
                HttpClientErrorException.Unauthorized.class,
                () -> client.get()
                        .uri("/api/v1/payments")
                        .header(TracingConstants.CORRELATION_ID_HEADER, "corr-gw-401")
                        .retrieve()
                        .toBodilessEntity()
        );
        assertEquals("corr-gw-401", ex.getResponseHeaders().getFirst(TracingConstants.CORRELATION_ID_HEADER));
        assertTrue(ex.getResponseBodyAsString().contains("INVALID_TOKEN"));
    }

    @Test
    void routesValidJwtWithCorrelationIdAndRejectsRevokedJti() throws Exception {
        String jti = UUID.randomUUID().toString();
        String token = signJwt(jti);

        RestClient client = RestClient.create("http://localhost:" + port);
        var response = client.get()
                .uri("/api/v1/payments")
                .header("Authorization", "Bearer " + token)
                .header(TracingConstants.CORRELATION_ID_HEADER, "corr-gw-route-1")
                .retrieve()
                .toEntity(Map.class);

        assertEquals(200, response.getStatusCode().value());
        assertEquals(Boolean.TRUE, response.getBody().get("routed"));
        assertEquals("corr-gw-route-1", response.getBody().get("correlationId"));

        redisTemplate.opsForValue().set("revoked:jti:" + jti, "1", Duration.ofMinutes(5)).block();

        HttpClientErrorException.Unauthorized revokedEx = assertThrows(
                HttpClientErrorException.Unauthorized.class,
                () -> client.get()
                        .uri("/api/v1/payments")
                        .header("Authorization", "Bearer " + token)
                        .retrieve()
                        .toBodilessEntity()
        );
        assertTrue(revokedEx.getResponseBodyAsString().contains("TOKEN_REVOKED"));
    }

    private String signJwt(String jti) throws Exception {
        Instant now = Instant.now();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(UUID.randomUUID().toString())
                .issuer("finflow-auth")
                .jwtID(jti)
                .claim("roles", List.of("ROLE_CUSTOMER"))
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(300)))
                .build();
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
        jwt.sign(new RSASSASigner((RSAPrivateKey) keyPair.getPrivate()));
        return jwt.serialize();
    }
}

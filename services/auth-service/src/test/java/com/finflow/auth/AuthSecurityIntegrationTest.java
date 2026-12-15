package com.finflow.auth;

import com.finflow.auth.config.RsaKeyProvider;
import com.finflow.auth.domain.Role;
import com.finflow.auth.domain.UserStatus;
import com.finflow.auth.dto.AuthTokenResponse;
import com.finflow.auth.dto.LoginRequest;
import com.finflow.auth.dto.LogoutRequest;
import com.finflow.auth.dto.RefreshRequest;
import com.finflow.auth.dto.RegisterRequest;
import com.finflow.auth.dto.UpdateUserRolesRequest;
import com.finflow.auth.dto.UpdateUserStatusRequest;
import com.finflow.auth.dto.UserProfileResponse;
import com.finflow.auth.repository.UserRepository;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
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

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class AuthSecurityIntegrationTest {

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
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
        registry.add("finflow.security.bruteforce.max-failed-attempts", () -> "5");
        registry.add("finflow.security.ratelimit.login-max-per-minute", () -> "25");
    }

    @LocalServerPort
    int port;

    @Autowired
    UserRepository userRepository;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    RsaKeyProvider rsaKeyProvider;

    private RestClient client() {
        return RestClient.create("http://localhost:" + port);
    }

    @Test
    void registrationLoginProfileIsolationAndCrossRoleRbac() {
        RestClient rest = client();

        // 1. Weak password rejected
        assertThrows(HttpClientErrorException.BadRequest.class, () ->
                rest.post().uri("/api/v1/auth/register")
                        .body(new RegisterRequest("weak@finflow.test", "short", "Weak User", "CUSTOMER", null))
                        .retrieve().toBodilessEntity());

        // 2. Self-registering as ADMIN or FRAUD_ANALYST forbidden
        assertThrows(HttpClientErrorException.Forbidden.class, () ->
                rest.post().uri("/api/v1/auth/register")
                        .body(new RegisterRequest("hacker@finflow.test", "StrongPass!1234", "Hacker", "ADMIN", null))
                        .retrieve().toBodilessEntity());

        // 3. Valid CUSTOMER & MERCHANT registration (bcrypt hash, never plaintext)
        UserProfileResponse customer = rest.post().uri("/api/v1/auth/register")
                .body(new RegisterRequest("cust1@finflow.test", "StrongPass!1234", "Customer One", "CUSTOMER", null))
                .retrieve().body(UserProfileResponse.class);
        assertNotNull(customer);
        assertEquals(List.of("ROLE_CUSTOMER"), customer.roles());

        String storedHash = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM users WHERE id = ?::uuid", String.class, customer.userId().toString());
        assertNotNull(storedHash);
        assertNotEquals("StrongPass!1234", storedHash);
        assertTrue(storedHash.startsWith("$2"));

        // Duplicate email rejected
        assertThrows(HttpClientErrorException.Conflict.class, () ->
                rest.post().uri("/api/v1/auth/register")
                        .body(new RegisterRequest("cust1@finflow.test", "StrongPass!1234", "Dup", "CUSTOMER", null))
                        .retrieve().toBodilessEntity());

        UserProfileResponse merchant = rest.post().uri("/api/v1/auth/register")
                .body(new RegisterRequest("merch1@finflow.test", "StrongPass!1234", "Merchant Owner", "MERCHANT", "Acme Pay"))
                .retrieve().body(UserProfileResponse.class);
        assertNotNull(merchant);
        assertEquals(List.of("ROLE_MERCHANT"), merchant.roles());

        // 4. Valid login + user isolation (/me returns strictly caller's data)
        AuthTokenResponse custTokens = rest.post().uri("/api/v1/auth/login")
                .body(new LoginRequest("cust1@finflow.test", "StrongPass!1234"))
                .retrieve().body(AuthTokenResponse.class);
        assertNotNull(custTokens);

        UserProfileResponse custMe = rest.get().uri("/api/v1/auth/me")
                .header("Authorization", "Bearer " + custTokens.accessToken())
                .retrieve().body(UserProfileResponse.class);
        assertEquals(customer.userId(), custMe.userId());
        assertEquals("cust1@finflow.test", custMe.email());

        // 5. Cross-role enforcement: CUSTOMER cannot access MERCHANT or ADMIN endpoints
        assertThrows(HttpClientErrorException.Forbidden.class, () ->
                rest.get().uri("/api/v1/auth/merchant/profile")
                        .header("Authorization", "Bearer " + custTokens.accessToken())
                        .retrieve().toBodilessEntity());

        assertThrows(HttpClientErrorException.Forbidden.class, () ->
                rest.get().uri("/api/v1/admin/users")
                        .header("Authorization", "Bearer " + custTokens.accessToken())
                        .retrieve().toBodilessEntity());

        // MERCHANT accesses merchant endpoint but NOT admin endpoint
        AuthTokenResponse merchTokens = rest.post().uri("/api/v1/auth/login")
                .body(new LoginRequest("merch1@finflow.test", "StrongPass!1234"))
                .retrieve().body(AuthTokenResponse.class);
        var merchProfile = rest.get().uri("/api/v1/auth/merchant/profile")
                .header("Authorization", "Bearer " + merchTokens.accessToken())
                .retrieve().body(Map.class);
        assertEquals("Acme Pay", merchProfile.get("merchantName"));

        assertThrows(HttpClientErrorException.Forbidden.class, () ->
                rest.get().uri("/api/v1/admin/stats")
                        .header("Authorization", "Bearer " + merchTokens.accessToken())
                        .retrieve().toBodilessEntity());
    }

    @Test
    void rejectsExpiredAndInvalidJwtAndEnforcesLogoutJtiRevocation() throws Exception {
        RestClient rest = client();

        // Register & login user
        rest.post().uri("/api/v1/auth/register")
                .body(new RegisterRequest("jwtuser@finflow.test", "StrongPass!1234", "Jwt User", "CUSTOMER", null))
                .retrieve().toBodilessEntity();
        AuthTokenResponse login = rest.post().uri("/api/v1/auth/login")
                .body(new LoginRequest("jwtuser@finflow.test", "StrongPass!1234"))
                .retrieve().body(AuthTokenResponse.class);
        assertNotNull(login);

        // Expired JWT rejected
        Instant past = Instant.now().minusSeconds(600);
        JWTClaimsSet expiredClaims = new JWTClaimsSet.Builder()
                .subject(login.user().userId().toString())
                .issuer("finflow-auth")
                .jwtID(UUID.randomUUID().toString())
                .claim("roles", List.of("ROLE_CUSTOMER"))
                .issueTime(Date.from(past.minusSeconds(300)))
                .expirationTime(Date.from(past))
                .build();
        SignedJWT expiredJwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(rsaKeyProvider.getKeyId()).build(),
                expiredClaims
        );
        expiredJwt.sign(new RSASSASigner(rsaKeyProvider.getPrivateKey()));

        assertThrows(HttpClientErrorException.Unauthorized.class, () ->
                rest.get().uri("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + expiredJwt.serialize())
                        .retrieve().toBodilessEntity());

        // Malformed / invalid JWT rejected
        assertThrows(HttpClientErrorException.Unauthorized.class, () ->
                rest.get().uri("/api/v1/auth/me")
                        .header("Authorization", "Bearer invalid.jwt.token")
                        .retrieve().toBodilessEntity());

        // Logout invalidates access token JTI in Redis
        rest.post().uri("/api/v1/auth/logout")
                .header("Authorization", "Bearer " + login.accessToken())
                .body(new LogoutRequest(login.refreshToken()))
                .retrieve().toBodilessEntity();

        HttpClientErrorException.Unauthorized revokedEx = assertThrows(HttpClientErrorException.Unauthorized.class, () ->
                rest.get().uri("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + login.accessToken())
                        .retrieve().toBodilessEntity());
        assertTrue(revokedEx.getResponseBodyAsString().contains("TOKEN_REVOKED"));
    }

    @Test
    void detectsRefreshTokenReuseRevokesFamilyAndEnforcesBruteForceLockAndAdminControls() {
        RestClient rest = client();

        // Register user & admin-to-be
        rest.post().uri("/api/v1/auth/register")
                .body(new RegisterRequest("rotate@finflow.test", "StrongPass!1234", "Rotate User", "CUSTOMER", null))
                .retrieve().toBodilessEntity();
        UserProfileResponse adminCreated = rest.post().uri("/api/v1/auth/register")
                .body(new RegisterRequest("admin1@finflow.test", "StrongPass!1234", "Platform Admin", "CUSTOMER", null))
                .retrieve().body(UserProfileResponse.class);
        // Promote admin1 in DB (since self-signup as ADMIN is forbidden)
        jdbcTemplate.update("UPDATE user_roles SET role = 'ROLE_ADMIN' WHERE user_id = ?::uuid",
                adminCreated.userId().toString());

        AuthTokenResponse first = rest.post().uri("/api/v1/auth/login")
                .body(new LoginRequest("rotate@finflow.test", "StrongPass!1234"))
                .retrieve().body(AuthTokenResponse.class);
        assertNotNull(first);

        // Rotate refresh token once -> succeeds
        AuthTokenResponse second = rest.post().uri("/api/v1/auth/refresh")
                .body(new RefreshRequest(first.refreshToken()))
                .retrieve().body(AuthTokenResponse.class);
        assertNotNull(second);
        assertNotEquals(first.refreshToken(), second.refreshToken());

        // Reuse OLD refresh token -> rejected AND revokes entire session family (including second token!)
        HttpClientErrorException.Unauthorized reuseEx = assertThrows(HttpClientErrorException.Unauthorized.class, () ->
                rest.post().uri("/api/v1/auth/refresh")
                        .body(new RefreshRequest(first.refreshToken()))
                        .retrieve().toBodilessEntity());
        assertTrue(reuseEx.getResponseBodyAsString().contains("TOKEN_REVOKED"));

        assertThrows(HttpClientErrorException.Unauthorized.class, () ->
                rest.post().uri("/api/v1/auth/refresh")
                        .body(new RefreshRequest(second.refreshToken()))
                        .retrieve().toBodilessEntity());

        // Brute-force protection: 5 bad passwords lock account
        for (int i = 0; i < 4; i++) {
            assertThrows(HttpClientErrorException.Unauthorized.class, () ->
                    rest.post().uri("/api/v1/auth/login")
                            .body(new LoginRequest("rotate@finflow.test", "WrongPass!999"))
                            .retrieve().toBodilessEntity());
        }
        HttpClientErrorException lockedEx = assertThrows(HttpClientErrorException.class, () ->
                rest.post().uri("/api/v1/auth/login")
                        .body(new LoginRequest("rotate@finflow.test", "WrongPass!999"))
                        .retrieve().toBodilessEntity());
        assertEquals(423, lockedEx.getStatusCode().value());

        // Even with correct password, locked account cannot log in
        HttpClientErrorException stillLocked = assertThrows(HttpClientErrorException.class, () ->
                rest.post().uri("/api/v1/auth/login")
                        .body(new LoginRequest("rotate@finflow.test", "StrongPass!1234"))
                        .retrieve().toBodilessEntity());
        assertEquals(423, stillLocked.getStatusCode().value());

        // Admin logs in, inspects stats & audit logs, unlocks user, and promotes a user to FRAUD_ANALYST
        AuthTokenResponse adminTokens = rest.post().uri("/api/v1/auth/login")
                .body(new LoginRequest("admin1@finflow.test", "StrongPass!1234"))
                .retrieve().body(AuthTokenResponse.class);

        var stats = rest.get().uri("/api/v1/admin/stats")
                .header("Authorization", "Bearer " + adminTokens.accessToken())
                .retrieve().body(Map.class);
        assertTrue(((Number) stats.get("lockedUsers")).intValue() >= 1);

        var auditLogs = rest.get().uri("/api/v1/admin/audit-logs")
                .header("Authorization", "Bearer " + adminTokens.accessToken())
                .retrieve().body(Map.class);
        assertTrue(((Number) auditLogs.get("totalElements")).intValue() >= 1);

        UserProfileResponse unlocked = rest.patch()
                .uri("/api/v1/admin/users/" + first.user().userId() + "/status")
                .header("Authorization", "Bearer " + adminTokens.accessToken())
                .body(new UpdateUserStatusRequest(UserStatus.ACTIVE, "Verified owner"))
                .retrieve().body(UserProfileResponse.class);
        assertEquals(UserStatus.ACTIVE, unlocked.status());

        UserProfileResponse analyst = rest.patch()
                .uri("/api/v1/admin/users/" + first.user().userId() + "/roles")
                .header("Authorization", "Bearer " + adminTokens.accessToken())
                .body(new UpdateUserRolesRequest(Set.of(Role.ROLE_FRAUD_ANALYST), "Analyst onboarding"))
                .retrieve().body(UserProfileResponse.class);
        assertEquals(List.of("ROLE_FRAUD_ANALYST"), analyst.roles());
    }

    @Test
    void enforcesIpRateLimitingOnLoginEndpoint() {
        RestClient rest = client();
        for (int i = 0; i < 25; i++) {
            assertThrows(HttpClientErrorException.Unauthorized.class, () ->
                    rest.post().uri("/api/v1/auth/login")
                            .header("X-Forwarded-For", "203.0.113.99")
                            .body(new LoginRequest("nobody@finflow.test", "WrongPass!999"))
                            .retrieve().toBodilessEntity());
        }
        HttpClientErrorException.TooManyRequests rlEx = assertThrows(
                HttpClientErrorException.TooManyRequests.class,
                () -> rest.post().uri("/api/v1/auth/login")
                        .header("X-Forwarded-For", "203.0.113.99")
                        .body(new LoginRequest("nobody@finflow.test", "WrongPass!999"))
                        .retrieve().toBodilessEntity());
        assertTrue(rlEx.getResponseBodyAsString().contains("RATE_LIMIT_EXCEEDED"));
    }
}

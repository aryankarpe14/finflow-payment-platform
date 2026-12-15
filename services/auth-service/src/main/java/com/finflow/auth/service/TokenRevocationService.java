package com.finflow.auth.service;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;

@Service
public class TokenRevocationService {

    private static final String REVOKED_JTI_PREFIX = "revoked:jti:";
    private static final String LOGIN_RATE_PREFIX = "auth:rl:login:";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final StringRedisTemplate redisTemplate;

    public TokenRevocationService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public void revokeAccessJti(String jti, long ttlSeconds) {
        if (jti == null || jti.isBlank()) {
            return;
        }
        long boundedTtl = Math.max(1L, ttlSeconds);
        redisTemplate.opsForValue().set(REVOKED_JTI_PREFIX + jti, "1", Duration.ofSeconds(boundedTtl));
    }

    public boolean isAccessJtiRevoked(String jti) {
        if (jti == null || jti.isBlank()) {
            return false;
        }
        return Boolean.TRUE.equals(redisTemplate.hasKey(REVOKED_JTI_PREFIX + jti));
    }

    public boolean allowLoginAttemptFromIp(String ipHash, int maxPerMinute) {
        String key = LOGIN_RATE_PREFIX + ipHash;
        Long count = redisTemplate.opsForValue().increment(key);
        if (count != null && count == 1L) {
            redisTemplate.expire(key, Duration.ofMinutes(1));
        }
        return count == null || count <= maxPerMinute;
    }

    public String generateOpaqueToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }
}

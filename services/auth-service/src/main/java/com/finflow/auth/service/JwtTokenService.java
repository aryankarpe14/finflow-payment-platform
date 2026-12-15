package com.finflow.auth.service;

import com.finflow.auth.config.RsaKeyProvider;
import com.finflow.auth.domain.Role;
import com.finflow.auth.domain.UserEntity;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtTokenService {

    private final RsaKeyProvider rsaKeyProvider;
    private final String issuer;
    private final long accessExpirationSeconds;

    public JwtTokenService(
            RsaKeyProvider rsaKeyProvider,
            @Value("${finflow.security.jwt.issuer:finflow-auth}") String issuer,
            @Value("${finflow.security.jwt.access-expiration-seconds:900}") long accessExpirationSeconds
    ) {
        this.rsaKeyProvider = rsaKeyProvider;
        this.issuer = issuer;
        this.accessExpirationSeconds = accessExpirationSeconds;
    }

    public String issueAccessToken(UserEntity user, Instant now) {
        Instant exp = now.plusSeconds(accessExpirationSeconds);
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(user.getId().toString())
                .issuer(issuer)
                .jwtID(UUID.randomUUID().toString())
                .claim("email", user.getEmail())
                .claim("roles", user.getRoles().stream().map(Role::name).sorted().toList())
                .issueTime(Date.from(now))
                .expirationTime(Date.from(exp))
                .build();

        JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.RS256)
                .keyID(rsaKeyProvider.getKeyId())
                .build();
        SignedJWT jwt = new SignedJWT(header, claims);
        try {
            jwt.sign(new RSASSASigner(rsaKeyProvider.getPrivateKey()));
            return jwt.serialize();
        } catch (JOSEException ex) {
            throw new IllegalStateException("Failed to sign JWT access token", ex);
        }
    }

    public long getAccessExpirationSeconds() {
        return accessExpirationSeconds;
    }
}

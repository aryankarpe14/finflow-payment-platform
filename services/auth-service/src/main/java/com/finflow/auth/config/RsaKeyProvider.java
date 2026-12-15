package com.finflow.auth.config;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Map;

@Component
public class RsaKeyProvider {

    private final RSAKey rsaJwk;

    public RsaKeyProvider(
            @Value("${finflow.security.jwt.key-id:finflow-rsa-1}") String keyId,
            @Value("${finflow.security.jwt.public-key-pem:}") String publicKeyPem,
            @Value("${finflow.security.jwt.private-key-pem:}") String privateKeyPem
    ) {
        KeyPair pair = resolveKeyPair(publicKeyPem, privateKeyPem);
        this.rsaJwk = new RSAKey.Builder((RSAPublicKey) pair.getPublic())
                .privateKey((RSAPrivateKey) pair.getPrivate())
                .keyID(keyId)
                .build();
    }

    public RSAPublicKey getPublicKey() {
        try {
            return rsaJwk.toRSAPublicKey();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to extract RSA public key", ex);
        }
    }

    public RSAPrivateKey getPrivateKey() {
        try {
            return rsaJwk.toRSAPrivateKey();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to extract RSA private key", ex);
        }
    }

    public String getKeyId() {
        return rsaJwk.getKeyID();
    }

    public Map<String, Object> getPublicJwkSetJson() {
        return new JWKSet(rsaJwk.toPublicJWK()).toJSONObject();
    }

    private KeyPair resolveKeyPair(String publicKeyPem, String privateKeyPem) {
        if (publicKeyPem != null && !publicKeyPem.isBlank()
                && privateKeyPem != null && !privateKeyPem.isBlank()) {
            try {
                KeyFactory kf = KeyFactory.getInstance("RSA");
                byte[] pubBytes = decodePem(publicKeyPem, "PUBLIC KEY");
                byte[] privBytes = decodePem(privateKeyPem, "PRIVATE KEY");
                return new KeyPair(
                        kf.generatePublic(new X509EncodedKeySpec(pubBytes)),
                        kf.generatePrivate(new PKCS8EncodedKeySpec(privBytes))
                );
            } catch (Exception ex) {
                throw new IllegalStateException("Invalid RSA PEM keys configured", ex);
            }
        }
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to generate RSA keypair", ex);
        }
    }

    private byte[] decodePem(String pem, String label) {
        String sanitized = pem
                .replace("-----BEGIN " + label + "-----", "")
                .replace("-----END " + label + "-----", "")
                .replaceAll("\\s+", "");
        return Base64.getDecoder().decode(sanitized);
    }
}

package com.finflow.auth;

import com.finflow.auth.config.RsaKeyProvider;
import com.finflow.auth.domain.Role;
import com.finflow.common.error.ErrorCode;
import com.finflow.common.error.FinFlowException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AuthServiceUnitTest {

    @Test
    @SuppressWarnings("unchecked")
    void generatesValidPublicRsaJwkSetWithoutExposingPrivateKey() {
        RsaKeyProvider provider = new RsaKeyProvider("test-key-1", "", "");
        assertNotNull(provider.getPublicKey());
        assertNotNull(provider.getPrivateKey());

        Map<String, Object> jwks = provider.getPublicJwkSetJson();
        assertTrue(jwks.containsKey("keys"));
        List<Map<String, Object>> keys = (List<Map<String, Object>>) jwks.get("keys");
        assertEquals(1, keys.size());
        assertEquals("RSA", keys.get(0).get("kty"));
        assertEquals("test-key-1", keys.get(0).get("kid"));
        assertFalse(keys.get(0).containsKey("d"), "Private key exponent must never appear in JWKS");
    }

    @Test
    void normalizesRolesAndRejectsUnknownRole() {
        assertEquals(Role.ROLE_CUSTOMER, Role.fromInput(null));
        assertEquals(Role.ROLE_CUSTOMER, Role.fromInput("customer"));
        assertEquals(Role.ROLE_MERCHANT, Role.fromInput("ROLE_MERCHANT"));
        assertEquals(Role.ROLE_FRAUD_ANALYST, Role.fromInput("fraud_analyst"));

        FinFlowException ex = assertThrows(FinFlowException.class, () -> Role.fromInput("SUPERUSER"));
        assertEquals(ErrorCode.VALIDATION_ERROR, ex.getErrorCode());
    }
}

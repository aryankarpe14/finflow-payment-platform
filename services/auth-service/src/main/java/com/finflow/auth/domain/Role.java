package com.finflow.auth.domain;

import com.finflow.common.error.ErrorCode;
import com.finflow.common.error.FinFlowException;

import java.util.Locale;

public enum Role {
    ROLE_CUSTOMER,
    ROLE_MERCHANT,
    ROLE_ADMIN,
    ROLE_FRAUD_ANALYST;

    public static Role fromInput(String raw) {
        if (raw == null || raw.isBlank()) {
            return ROLE_CUSTOMER;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        if (!normalized.startsWith("ROLE_")) {
            normalized = "ROLE_" + normalized;
        }
        for (Role role : values()) {
            if (role.name().equals(normalized)) {
                return role;
            }
        }
        throw new FinFlowException(400, ErrorCode.VALIDATION_ERROR, "Invalid role: " + raw);
    }
}

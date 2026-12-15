package com.finflow.common.money;

import com.finflow.common.error.ErrorCode;
import com.finflow.common.error.FinFlowException;

import java.util.Arrays;

public enum CurrencyCode {
    USD(2),
    EUR(2),
    GBP(2),
    INR(2),
    JPY(0);

    private final int minorUnits;

    CurrencyCode(int minorUnits) {
        this.minorUnits = minorUnits;
    }

    public int getMinorUnits() {
        return minorUnits;
    }

    public static CurrencyCode fromCode(String code) {
        if (code == null || code.isBlank()) {
            throw new FinFlowException(400, ErrorCode.UNSUPPORTED_CURRENCY, "Currency code is required");
        }
        return Arrays.stream(values())
                .filter(c -> c.name().equalsIgnoreCase(code.trim()))
                .findFirst()
                .orElseThrow(() -> new FinFlowException(
                        400, ErrorCode.UNSUPPORTED_CURRENCY, "Unsupported currency code: " + code));
    }
}

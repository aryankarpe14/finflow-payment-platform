package com.finflow.common.money;

import com.finflow.common.error.ErrorCode;
import com.finflow.common.error.FinFlowException;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class MoneyUtils {

    public static final int STORAGE_SCALE = 4;
    public static final RoundingMode FINANCIAL_ROUNDING = RoundingMode.HALF_EVEN;

    private MoneyUtils() {
    }

    public static BigDecimal normalizeForStorage(BigDecimal amount, CurrencyCode currency) {
        validatePositiveWithScale(amount, currency);
        return amount.setScale(STORAGE_SCALE, FINANCIAL_ROUNDING);
    }

    public static void validatePositiveWithScale(BigDecimal amount, CurrencyCode currency) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new FinFlowException(400, ErrorCode.VALIDATION_ERROR, "Monetary amount must be greater than zero");
        }
        BigDecimal stripped = amount.stripTrailingZeros();
        int effectiveScale = Math.max(0, stripped.scale());
        if (effectiveScale > currency.getMinorUnits()) {
            throw new FinFlowException(
                    400,
                    ErrorCode.VALIDATION_ERROR,
                    "Amount precision exceeds allowed minor units (" + currency.getMinorUnits() + ") for " + currency.name());
        }
    }

    public static BigDecimal zeroStorageAmount() {
        return BigDecimal.ZERO.setScale(STORAGE_SCALE, FINANCIAL_ROUNDING);
    }
}

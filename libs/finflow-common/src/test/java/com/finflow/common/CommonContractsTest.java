package com.finflow.common;

import com.finflow.common.error.ErrorCode;
import com.finflow.common.error.FinFlowException;
import com.finflow.common.event.EventEnvelope;
import com.finflow.common.money.CurrencyCode;
import com.finflow.common.money.MoneyUtils;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CommonContractsTest {

    @Test
    void normalizesUsdAmountToFourDecimalStorageScale() {
        BigDecimal normalized = MoneyUtils.normalizeForStorage(new BigDecimal("125.50"), CurrencyCode.USD);
        assertEquals("125.5000", normalized.toPlainString());
    }

    @Test
    void rejectsExcessMinorUnitsForJpy() {
        FinFlowException ex = assertThrows(FinFlowException.class,
                () -> MoneyUtils.normalizeForStorage(new BigDecimal("100.50"), CurrencyCode.JPY));
        assertEquals(ErrorCode.VALIDATION_ERROR, ex.getErrorCode());
    }

    @Test
    void rejectsNonPositiveAmount() {
        FinFlowException ex = assertThrows(FinFlowException.class,
                () -> MoneyUtils.normalizeForStorage(BigDecimal.ZERO, CurrencyCode.USD));
        assertEquals(ErrorCode.VALIDATION_ERROR, ex.getErrorCode());
    }

    @Test
    void rejectsUnsupportedCurrency() {
        FinFlowException ex = assertThrows(FinFlowException.class,
                () -> CurrencyCode.fromCode("XYZ"));
        assertEquals(ErrorCode.UNSUPPORTED_CURRENCY, ex.getErrorCode());
    }

    @Test
    void createsEventEnvelopeWithUtcTimestampAndCausationFallback() {
        EventEnvelope<Map<String, String>> env = EventEnvelope.create(
                "PAYMENT_INITIATED", "1.0", "payment-service", "corr-123", null, Map.of("k", "v"));
        assertNotNull(env.eventId());
        assertEquals(env.eventId(), env.causationId());
        assertNotNull(env.occurredAtUtc());
        assertEquals("corr-123", env.correlationId());

        UUID parentId = UUID.randomUUID();
        EventEnvelope<String> child = EventEnvelope.create(
                "CHILD", "1.0", "ledger-service", "corr-123", parentId, "ok");
        assertEquals(parentId, child.causationId());
    }
}

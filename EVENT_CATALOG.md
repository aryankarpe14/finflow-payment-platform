# FinFlow – Kafka Event Catalog

**Broker Mode:** Apache Kafka KRaft (Single-node local dev, 3 partitions per topic)  
**Naming Convention:** `finflow.<domain>.<event-kebab>.v<major>`  
**Retry Topics:** `<topic>.retry-0`, `<topic>.retry-1`, `<topic>.retry-2` (Spring Kafka `@RetryableTopic`)  
**Dead-Letter Topics:** `<topic>.dlq`

---

## 1. Standard Event Envelope

Every Kafka message uses JSON serialization with UTF-8 encoding and the following mandatory envelope:

```json
{
  "eventId": "d290f1ee-6c54-4b01-90e6-d701748f0851",
  "eventType": "PAYMENT_INITIATED",
  "eventVersion": "1.0",
  "occurredAtUtc": "2026-12-15T06:45:00.123Z",
  "producer": "payment-service",
  "correlationId": "f47ac10b-58cc-4372-a567-0e02b2c3d479",
  "causationId": "d290f1ee-6c54-4b01-90e6-d701748f0851",
  "payload": {}
}
```

### Partitioning Strategy
- All payment/fraud/ledger Saga events use **`paymentId`** (as UTF-8 string) as the Kafka message key so every event for a given payment lands on the **same partition** and preserves causal ordering.
- Account-level notifications or deposits use **`accountId`** / **`userId`**.

---

## 2. Topic & Event Inventory

| Topic | Producer | Consumers | Partition Key | Description |
|---|---|---|---|---|
| `finflow.payment.initiated.v1` | `payment-service` | `notification-service` | `paymentId` | Payment created in `INITIATED` state |
| `finflow.fraud.check-requested.v1` | `payment-service` | `fraud-service` | `paymentId` | Requests risk scoring for payment |
| `finflow.fraud.decision-recorded.v1` | `fraud-service` | `payment-service`, `notification-service` | `paymentId` | Publishes `APPROVE`, `REVIEW`, or `REJECT` with score & rules |
| `finflow.ledger.reserve-requested.v1` | `payment-service` | `ledger-service` | `paymentId` | Requests hold on `sourceAccountId` |
| `finflow.ledger.funds-reserved.v1` | `ledger-service` | `payment-service` | `paymentId` | Confirms hold (`HOLD_ACQUIRED`) or failure (`INSUFFICIENT_FUNDS`) |
| `finflow.ledger.settlement-requested.v1` | `payment-service` | `ledger-service` | `paymentId` | Requests balanced double-entry settlement & fee split |
| `finflow.ledger.hold-release-requested.v1` | `payment-service` | `ledger-service` | `paymentId` | Compensating command to release hold after PSP decline/cancel |
| `finflow.ledger.entries-posted.v1` | `ledger-service` | `payment-service`, `notification-service` | `paymentId` | Confirms balanced journal entries posted (`SETTLED` / `REFUNDED` / `HOLD_RELEASED`) |
| `finflow.payment.completed.v1` | `payment-service` | `notification-service` | `paymentId` | Payment reached `COMPLETED` |
| `finflow.payment.failed.v1` | `payment-service` | `notification-service` | `paymentId` | Payment reached `FAILED` or `REJECTED` or `CANCELLED` |
| `finflow.payment.refund-requested.v1` | `payment-service` | `ledger-service` | `paymentId` | Requests balanced reversal entries after PSP refund succeeds |
| `finflow.payment.refunded.v1` | `payment-service` | `notification-service` | `paymentId` | Refund reached `REFUNDED` |

---

## 3. Payload Schemas

### 3.1 `finflow.fraud.check-requested.v1`
```json
{
  "paymentId": "9c0a1b2c-...",
  "payerUserId": "a1b2c3d4-...",
  "sourceAccountId": "11111111-...",
  "payeeAccountId": "22222222-...",
  "amount": "125.5000",
  "currency": "USD",
  "clientIpHash": "9f86d081...",
  "requestedAtUtc": "2026-12-15T06:45:00Z"
}
```

### 3.2 `finflow.fraud.decision-recorded.v1`
```json
{
  "paymentId": "9c0a1b2c-...",
  "evaluationId": "7e6d5c4b-...",
  "riskScore": 18,
  "decision": "APPROVE",
  "modelVersion": "finflow-risk-v1.0",
  "reasons": ["NORMAL_VELOCITY", "TRUSTED_AMOUNT_RANGE"]
}
```

### 3.3 `finflow.ledger.reserve-requested.v1`
```json
{
  "paymentId": "9c0a1b2c-...",
  "sourceAccountId": "11111111-...",
  "amount": "125.5000",
  "currency": "USD"
}
```

### 3.4 `finflow.ledger.funds-reserved.v1`
```json
{
  "paymentId": "9c0a1b2c-...",
  "holdId": "44444444-...",
  "outcome": "RESERVED",
  "failureReason": null
}
```
*(When insufficient balance: `outcome: "REJECTED_INSUFFICIENT_FUNDS"`, `holdId: null`, `failureReason: "Available balance below requested amount"`.)*

### 3.5 `finflow.ledger.settlement-requested.v1`
```json
{
  "paymentId": "9c0a1b2c-...",
  "sourceAccountId": "11111111-...",
  "payeeAccountId": "22222222-...",
  "grossAmount": "125.5000",
  "feeAmount": "1.2600",
  "netPayeeAmount": "124.2400",
  "currency": "USD",
  "providerReference": "SIM-PSP-987654"
}
```

### 3.6 `finflow.ledger.entries-posted.v1`
```json
{
  "paymentId": "9c0a1b2c-...",
  "ledgerTransactionId": "55555555-...",
  "operation": "PAYMENT_SETTLEMENT",
  "currency": "USD",
  "totalAmount": "125.5000",
  "postedAtUtc": "2026-12-15T06:45:01Z"
}
```

---

## 4. Retry, Backoff, DLQ & Schema Evolution Rules

1. **Retry & Backoff:** Transient consumer errors (`TransientDataAccessException`, network/Redis timeouts) retry 3 times via exponential backoff (`1s` → `5s` → `25s`).
2. **DLQ Routing:** Exhausted retries or non-retryable deserialization/domain invariant exceptions route to `<topic>.dlq` with original payload + headers (`x-original-topic`, `x-exception-fqcn`, `x-exception-message`, `x-correlation-id`).
3. **Consumer Idempotency:** Every consumer executes `INSERT INTO processed_events (event_id, consumer_group, processed_at_utc) ON CONFLICT DO NOTHING`; if 0 rows affected, the event is skipped cleanly.
4. **Versioning Policy:** Backward-compatible additions (new optional JSON properties) stay on `.v1` (`@JsonIgnoreProperties(ignoreUnknown = true)`). Breaking structural changes require publishing `.v2` topics and dual-consuming during migration.

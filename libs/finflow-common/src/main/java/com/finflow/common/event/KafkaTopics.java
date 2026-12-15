package com.finflow.common.event;

public final class KafkaTopics {

    private KafkaTopics() {
    }

    public static final String PAYMENT_INITIATED_V1 = "finflow.payment.initiated.v1";
    public static final String PAYMENT_COMPLETED_V1 = "finflow.payment.completed.v1";
    public static final String PAYMENT_FAILED_V1 = "finflow.payment.failed.v1";
    public static final String PAYMENT_REFUND_REQUESTED_V1 = "finflow.payment.refund-requested.v1";
    public static final String PAYMENT_REFUNDED_V1 = "finflow.payment.refunded.v1";

    public static final String FRAUD_CHECK_REQUESTED_V1 = "finflow.fraud.check-requested.v1";
    public static final String FRAUD_DECISION_RECORDED_V1 = "finflow.fraud.decision-recorded.v1";

    public static final String LEDGER_RESERVE_REQUESTED_V1 = "finflow.ledger.reserve-requested.v1";
    public static final String LEDGER_FUNDS_RESERVED_V1 = "finflow.ledger.funds-reserved.v1";
    public static final String LEDGER_SETTLEMENT_REQUESTED_V1 = "finflow.ledger.settlement-requested.v1";
    public static final String LEDGER_HOLD_RELEASE_REQUESTED_V1 = "finflow.ledger.hold-release-requested.v1";
    public static final String LEDGER_ENTRIES_POSTED_V1 = "finflow.ledger.entries-posted.v1";
}

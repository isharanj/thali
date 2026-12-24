-- ---------- Payments: Razorpay order, refund, cancelled state ----------
-- gateway_order_id  : Razorpay's own id for the payment order created at checkout (order_xxx)
-- transaction_reference (existing) : Razorpay's payment id once the customer has paid (pay_xxx)
-- refund_reference  : Razorpay's refund id (rfnd_xxx)
ALTER TABLE payments DROP CHECK ck_payments_status;

ALTER TABLE payments
    ADD COLUMN gateway_order_id VARCHAR(64)  NULL,
    ADD COLUMN refund_reference VARCHAR(64)  NULL,
    ADD COLUMN failure_reason   VARCHAR(255) NULL;

-- One payment per order from now on. The unique key also serves the foreign key, so the plain index is dropped.
ALTER TABLE payments
    ADD CONSTRAINT ck_payments_status CHECK (status IN ('PENDING', 'PAID', 'FAILED', 'REFUNDED', 'CANCELLED')),
    ADD CONSTRAINT ck_payments_gateway CHECK (method <> 'CASH_ON_DELIVERY' OR gateway_order_id IS NULL),
    ADD CONSTRAINT uq_payments_gateway_order UNIQUE (gateway_order_id),
    ADD CONSTRAINT uq_payments_order UNIQUE (order_id),
    DROP KEY idx_payments_order;

-- Every webhook event Razorpay sends has a unique id. Storing it (with a UNIQUE key) is what makes the webhook idempotent:
-- the same event delivered twice, even at the same instant, can be recorded only once.
CREATE TABLE payment_webhook_events (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    event_id   VARCHAR(100) NOT NULL,
    event_type VARCHAR(60)  NOT NULL,
    created_at DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_webhook_events_event_id UNIQUE (event_id)
) ENGINE = InnoDB;

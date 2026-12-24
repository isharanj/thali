-- The order lifecycle uses ACCEPTED (restaurant accepted the order) instead of CONFIRMED.
-- The old check constraints must go first, otherwise the UPDATEs below would violate them.
ALTER TABLE orders DROP CHECK ck_orders_status;
ALTER TABLE order_status_history DROP CHECK ck_status_history_to;

UPDATE orders SET status = 'ACCEPTED' WHERE status = 'CONFIRMED';
UPDATE order_status_history SET from_status = 'ACCEPTED' WHERE from_status = 'CONFIRMED';
UPDATE order_status_history SET to_status = 'ACCEPTED' WHERE to_status = 'CONFIRMED';

ALTER TABLE orders
    ADD CONSTRAINT ck_orders_status CHECK (status IN ('PLACED', 'ACCEPTED', 'PREPARING', 'OUT_FOR_DELIVERY', 'DELIVERED', 'CANCELLED')),
    -- Optimistic locking: if two people change the same order at the same moment, the second save fails instead of silently overwriting the first.
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

ALTER TABLE order_status_history
    ADD CONSTRAINT ck_status_history_to CHECK (to_status IN ('PLACED', 'ACCEPTED', 'PREPARING', 'OUT_FOR_DELIVERY', 'DELIVERED', 'CANCELLED')),
    ADD CONSTRAINT ck_status_history_from CHECK (from_status IS NULL OR from_status IN ('PLACED', 'ACCEPTED', 'PREPARING', 'OUT_FOR_DELIVERY', 'DELIVERED', 'CANCELLED'));

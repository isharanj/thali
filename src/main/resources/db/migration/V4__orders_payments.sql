CREATE TABLE orders (
    id                         BIGINT         NOT NULL AUTO_INCREMENT,
    customer_id                BIGINT         NOT NULL,
    restaurant_id              BIGINT         NOT NULL,
    delivery_address_id        BIGINT         NULL,
    delivery_address_snapshot  VARCHAR(500)   NOT NULL,
    coupon_id                  BIGINT         NULL,
    status                     VARCHAR(20)    NOT NULL DEFAULT 'PLACED',
    subtotal                   DECIMAL(10, 2) NOT NULL DEFAULT 0.00,
    delivery_fee               DECIMAL(10, 2) NOT NULL DEFAULT 0.00,
    discount_amount            DECIMAL(10, 2) NOT NULL DEFAULT 0.00,
    total_amount               DECIMAL(10, 2) NOT NULL DEFAULT 0.00,
    notes                      VARCHAR(255)   NULL,
    created_at                 DATETIME(6)    NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at                 DATETIME(6)    NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_orders_customer FOREIGN KEY (customer_id) REFERENCES users (id),
    CONSTRAINT fk_orders_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurants (id),
    CONSTRAINT fk_orders_address FOREIGN KEY (delivery_address_id) REFERENCES addresses (id) ON DELETE SET NULL,
    CONSTRAINT fk_orders_coupon FOREIGN KEY (coupon_id) REFERENCES coupons (id),
    CONSTRAINT ck_orders_status CHECK (status IN ('PLACED', 'CONFIRMED', 'PREPARING', 'OUT_FOR_DELIVERY', 'DELIVERED', 'CANCELLED')),
    CONSTRAINT ck_orders_money CHECK (subtotal >= 0 AND delivery_fee >= 0 AND discount_amount >= 0 AND total_amount >= 0),
    KEY idx_orders_customer_created (customer_id, created_at),
    KEY idx_orders_restaurant_status_created (restaurant_id, status, created_at),
    KEY idx_orders_address (delivery_address_id),
    KEY idx_orders_coupon (coupon_id)
) ENGINE = InnoDB;

-- Price and name are copied from the menu at order time, so later menu edits never change past orders.
CREATE TABLE order_items (
    id           BIGINT         NOT NULL AUTO_INCREMENT,
    order_id     BIGINT         NOT NULL,
    menu_item_id BIGINT         NULL,
    item_name    VARCHAR(120)   NOT NULL,
    unit_price   DECIMAL(10, 2) NOT NULL,
    quantity     INT            NOT NULL,
    line_total   DECIMAL(10, 2) NOT NULL,
    created_at   DATETIME(6)    NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at   DATETIME(6)    NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_order_items_order FOREIGN KEY (order_id) REFERENCES orders (id) ON DELETE CASCADE,
    CONSTRAINT fk_order_items_menu_item FOREIGN KEY (menu_item_id) REFERENCES menu_items (id) ON DELETE SET NULL,
    CONSTRAINT ck_order_items_values CHECK (unit_price >= 0 AND quantity > 0 AND line_total >= 0),
    KEY idx_order_items_order (order_id),
    KEY idx_order_items_menu_item (menu_item_id)
) ENGINE = InnoDB;

CREATE TABLE order_status_history (
    id                 BIGINT       NOT NULL AUTO_INCREMENT,
    order_id           BIGINT       NOT NULL,
    from_status        VARCHAR(20)  NULL,
    to_status          VARCHAR(20)  NOT NULL,
    changed_by_user_id BIGINT       NULL,
    note               VARCHAR(255) NULL,
    created_at         DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_status_history_order FOREIGN KEY (order_id) REFERENCES orders (id) ON DELETE CASCADE,
    CONSTRAINT fk_status_history_user FOREIGN KEY (changed_by_user_id) REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT ck_status_history_to CHECK (to_status IN ('PLACED', 'CONFIRMED', 'PREPARING', 'OUT_FOR_DELIVERY', 'DELIVERED', 'CANCELLED')),
    KEY idx_status_history_order_created (order_id, created_at),
    KEY idx_status_history_user (changed_by_user_id)
) ENGINE = InnoDB;

-- An order can have several payment rows (e.g. a failed attempt, then a successful retry).
CREATE TABLE payments (
    id                    BIGINT         NOT NULL AUTO_INCREMENT,
    order_id              BIGINT         NOT NULL,
    amount                DECIMAL(10, 2) NOT NULL,
    method                VARCHAR(20)    NOT NULL,
    status                VARCHAR(20)    NOT NULL DEFAULT 'PENDING',
    transaction_reference VARCHAR(100)   NULL,
    created_at            DATETIME(6)    NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at            DATETIME(6)    NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_payments_transaction_reference UNIQUE (transaction_reference),
    CONSTRAINT fk_payments_order FOREIGN KEY (order_id) REFERENCES orders (id),
    CONSTRAINT ck_payments_amount CHECK (amount >= 0),
    CONSTRAINT ck_payments_method CHECK (method IN ('CARD', 'UPI', 'CASH_ON_DELIVERY')),
    CONSTRAINT ck_payments_status CHECK (status IN ('PENDING', 'PAID', 'FAILED', 'REFUNDED')),
    KEY idx_payments_order (order_id)
) ENGINE = InnoDB;

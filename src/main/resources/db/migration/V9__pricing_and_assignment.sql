-- ---------- Coupons ----------
-- Types become PERCENTAGE / FLAT / FREE_DELIVERY (FIXED is renamed FLAT).
-- Usage is now counted from coupon_redemptions (so a cancelled order frees its use), which makes times_used redundant.
ALTER TABLE coupons DROP CHECK ck_coupons_type;
ALTER TABLE coupons DROP CHECK ck_coupons_value;
UPDATE coupons SET discount_type = 'FLAT' WHERE discount_type = 'FIXED';

ALTER TABLE coupons
    ADD COLUMN per_user_limit INT NULL,
    DROP COLUMN times_used;

ALTER TABLE coupons
    ADD CONSTRAINT ck_coupons_type CHECK (discount_type IN ('PERCENTAGE', 'FLAT', 'FREE_DELIVERY')),
    ADD CONSTRAINT ck_coupons_value CHECK (
        (discount_type = 'FREE_DELIVERY' AND discount_value = 0)
        OR (discount_type = 'FLAT' AND discount_value > 0)
        OR (discount_type = 'PERCENTAGE' AND discount_value > 0 AND discount_value <= 100)),
    ADD CONSTRAINT ck_coupons_limits CHECK (
        (usage_limit IS NULL OR usage_limit > 0) AND (per_user_limit IS NULL OR per_user_limit > 0));

-- One row each time a coupon is used on an order. Counting rows (ignoring cancelled orders) gives total and per-user usage.
CREATE TABLE coupon_redemptions (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    coupon_id  BIGINT      NOT NULL,
    user_id    BIGINT      NOT NULL,
    order_id   BIGINT      NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_coupon_redemptions_order UNIQUE (order_id),
    CONSTRAINT fk_coupon_redemptions_coupon FOREIGN KEY (coupon_id) REFERENCES coupons (id),
    CONSTRAINT fk_coupon_redemptions_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_coupon_redemptions_order FOREIGN KEY (order_id) REFERENCES orders (id),
    KEY idx_coupon_redemptions_coupon_user (coupon_id, user_id),
    KEY idx_coupon_redemptions_user (user_id)
) ENGINE = InnoDB;

-- ---------- The itemized bill on an order ----------
-- total = (subtotal - discount_amount) + (delivery_fee - delivery_discount) + gst_amount
ALTER TABLE orders DROP CHECK ck_orders_money;
ALTER TABLE orders
    ADD COLUMN delivery_discount DECIMAL(10, 2) NOT NULL DEFAULT 0.00,
    ADD COLUMN gst_rate          DECIMAL(5, 4)  NOT NULL DEFAULT 0.0000,
    ADD COLUMN gst_amount        DECIMAL(10, 2) NOT NULL DEFAULT 0.00,
    ADD COLUMN coupon_code       VARCHAR(40)    NULL;
ALTER TABLE orders
    ADD CONSTRAINT ck_orders_money CHECK (
        subtotal >= 0 AND delivery_fee >= 0 AND discount_amount >= 0 AND delivery_discount >= 0
        AND gst_amount >= 0 AND total_amount >= 0
        AND discount_amount <= subtotal AND delivery_discount <= delivery_fee);

-- ---------- Delivery partner assignment ----------
-- Restaurant position, needed to find the nearest partner.
ALTER TABLE restaurants
    ADD COLUMN latitude  DECIMAL(9, 6) NULL,
    ADD COLUMN longitude DECIMAL(9, 6) NULL;

-- A partner's last known position and whether they are on duty. Kept apart from users: only partners have it.
CREATE TABLE delivery_partner_profiles (
    id                  BIGINT        NOT NULL AUTO_INCREMENT,
    user_id             BIGINT        NOT NULL,
    latitude            DECIMAL(9, 6) NULL,
    longitude           DECIMAL(9, 6) NULL,
    is_available        BOOLEAN       NOT NULL DEFAULT FALSE,
    location_updated_at DATETIME(6)   NULL,
    created_at          DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at          DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_partner_profiles_user UNIQUE (user_id),
    CONSTRAINT fk_partner_profiles_user FOREIGN KEY (user_id) REFERENCES users (id),
    KEY idx_partner_profiles_available (is_available)
) ENGINE = InnoDB;

-- A partner now ACCEPTS an assignment before picking the order up.
ALTER TABLE delivery_assignments DROP CHECK ck_delivery_assignments_status;
ALTER TABLE delivery_assignments
    ADD COLUMN accepted_at DATETIME(6) NULL,
    ADD CONSTRAINT ck_delivery_assignments_status CHECK (status IN ('ASSIGNED', 'ACCEPTED', 'PICKED_UP', 'DELIVERED', 'CANCELLED'));

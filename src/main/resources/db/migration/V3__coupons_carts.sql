CREATE TABLE coupons (
    id               BIGINT         NOT NULL AUTO_INCREMENT,
    code             VARCHAR(40)    NOT NULL,
    description      VARCHAR(200)   NULL,
    discount_type    VARCHAR(12)    NOT NULL,
    discount_value   DECIMAL(10, 2) NOT NULL,
    min_order_amount DECIMAL(10, 2) NOT NULL DEFAULT 0.00,
    max_discount     DECIMAL(10, 2) NULL,
    valid_from       DATETIME(6)    NOT NULL,
    valid_until      DATETIME(6)    NOT NULL,
    usage_limit      INT            NULL,
    times_used       INT            NOT NULL DEFAULT 0,
    is_active        BOOLEAN        NOT NULL DEFAULT TRUE,
    created_at       DATETIME(6)    NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at       DATETIME(6)    NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_coupons_code UNIQUE (code),
    CONSTRAINT ck_coupons_type CHECK (discount_type IN ('PERCENTAGE', 'FIXED')),
    CONSTRAINT ck_coupons_value CHECK (discount_value > 0),
    CONSTRAINT ck_coupons_window CHECK (valid_until > valid_from),
    KEY idx_coupons_active_window (is_active, valid_from, valid_until)
) ENGINE = InnoDB;

-- One cart per customer. A cart holds items from a single restaurant (restaurant_id is NULL while empty).
CREATE TABLE carts (
    id            BIGINT      NOT NULL AUTO_INCREMENT,
    user_id       BIGINT      NOT NULL,
    restaurant_id BIGINT      NULL,
    created_at    DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at    DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_carts_user UNIQUE (user_id),
    CONSTRAINT fk_carts_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_carts_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurants (id),
    KEY idx_carts_restaurant (restaurant_id)
) ENGINE = InnoDB;

-- Cart items do NOT store a price: the cart always shows the current menu price.
CREATE TABLE cart_items (
    id           BIGINT      NOT NULL AUTO_INCREMENT,
    cart_id      BIGINT      NOT NULL,
    menu_item_id BIGINT      NOT NULL,
    quantity     INT         NOT NULL,
    created_at   DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at   DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_cart_items_cart_menu_item UNIQUE (cart_id, menu_item_id),
    CONSTRAINT fk_cart_items_cart FOREIGN KEY (cart_id) REFERENCES carts (id) ON DELETE CASCADE,
    CONSTRAINT fk_cart_items_menu_item FOREIGN KEY (menu_item_id) REFERENCES menu_items (id),
    CONSTRAINT ck_cart_items_quantity CHECK (quantity > 0),
    KEY idx_cart_items_menu_item (menu_item_id)
) ENGINE = InnoDB;

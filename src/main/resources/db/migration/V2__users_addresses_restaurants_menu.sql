-- Extend users (created in V1): phone, soft-delete flag, updated_at, and a guard on the role values.
ALTER TABLE users
    ADD COLUMN phone      VARCHAR(20) NULL,
    ADD COLUMN is_active  BOOLEAN     NOT NULL DEFAULT TRUE,
    ADD COLUMN updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    ADD CONSTRAINT ck_users_role CHECK (role IN ('CUSTOMER', 'RESTAURANT_OWNER', 'DELIVERY_PARTNER', 'ADMIN'));

CREATE TABLE addresses (
    id          BIGINT        NOT NULL AUTO_INCREMENT,
    user_id     BIGINT        NOT NULL,
    label       VARCHAR(40)   NOT NULL,
    line1       VARCHAR(150)  NOT NULL,
    line2       VARCHAR(150)  NULL,
    city        VARCHAR(80)   NOT NULL,
    postal_code VARCHAR(20)   NOT NULL,
    latitude    DECIMAL(9, 6) NULL,
    longitude   DECIMAL(9, 6) NULL,
    is_default  BOOLEAN       NOT NULL DEFAULT FALSE,
    created_at  DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at  DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_addresses_user FOREIGN KEY (user_id) REFERENCES users (id),
    KEY idx_addresses_user (user_id)
) ENGINE = InnoDB;

CREATE TABLE restaurants (
    id               BIGINT         NOT NULL AUTO_INCREMENT,
    owner_id         BIGINT         NOT NULL,
    name             VARCHAR(120)   NOT NULL,
    description      VARCHAR(500)   NULL,
    cuisine          VARCHAR(60)    NULL,
    address_line     VARCHAR(200)   NOT NULL,
    city             VARCHAR(80)    NOT NULL,
    phone            VARCHAR(20)    NULL,
    delivery_fee     DECIMAL(10, 2) NOT NULL DEFAULT 0.00,
    min_order_amount DECIMAL(10, 2) NOT NULL DEFAULT 0.00,
    is_open          BOOLEAN        NOT NULL DEFAULT TRUE,
    is_active        BOOLEAN        NOT NULL DEFAULT TRUE,
    created_at       DATETIME(6)    NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at       DATETIME(6)    NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_restaurants_owner FOREIGN KEY (owner_id) REFERENCES users (id),
    CONSTRAINT ck_restaurants_money CHECK (delivery_fee >= 0 AND min_order_amount >= 0),
    KEY idx_restaurants_owner (owner_id),
    KEY idx_restaurants_city_active (city, is_active),
    KEY idx_restaurants_cuisine (cuisine),
    KEY idx_restaurants_name (name)
) ENGINE = InnoDB;

CREATE TABLE menu_categories (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    restaurant_id BIGINT       NOT NULL,
    name          VARCHAR(80)  NOT NULL,
    sort_order    INT          NOT NULL DEFAULT 0,
    created_at    DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at    DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_menu_categories_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurants (id),
    CONSTRAINT uq_menu_categories_restaurant_name UNIQUE (restaurant_id, name)
) ENGINE = InnoDB;

CREATE TABLE menu_items (
    id            BIGINT         NOT NULL AUTO_INCREMENT,
    category_id   BIGINT         NOT NULL,
    name          VARCHAR(120)   NOT NULL,
    description   VARCHAR(500)   NULL,
    price         DECIMAL(10, 2) NOT NULL,
    is_vegetarian BOOLEAN        NOT NULL DEFAULT FALSE,
    is_available  BOOLEAN        NOT NULL DEFAULT TRUE,
    image_url     VARCHAR(255)   NULL,
    created_at    DATETIME(6)    NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at    DATETIME(6)    NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_menu_items_category FOREIGN KEY (category_id) REFERENCES menu_categories (id),
    CONSTRAINT ck_menu_items_price CHECK (price >= 0),
    KEY idx_menu_items_category_available (category_id, is_available)
) ENGINE = InnoDB;

-- One assignment per order (UNIQUE order_id). If reassignment history is needed later, drop the unique key in a new migration.
CREATE TABLE delivery_assignments (
    id           BIGINT      NOT NULL AUTO_INCREMENT,
    order_id     BIGINT      NOT NULL,
    partner_id   BIGINT      NOT NULL,
    status       VARCHAR(20) NOT NULL DEFAULT 'ASSIGNED',
    picked_up_at DATETIME(6) NULL,
    delivered_at DATETIME(6) NULL,
    created_at   DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at   DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_delivery_assignments_order UNIQUE (order_id),
    CONSTRAINT fk_delivery_assignments_order FOREIGN KEY (order_id) REFERENCES orders (id),
    CONSTRAINT fk_delivery_assignments_partner FOREIGN KEY (partner_id) REFERENCES users (id),
    CONSTRAINT ck_delivery_assignments_status CHECK (status IN ('ASSIGNED', 'PICKED_UP', 'DELIVERED', 'CANCELLED')),
    KEY idx_delivery_assignments_partner_status (partner_id, status)
) ENGINE = InnoDB;

-- One review per order (UNIQUE order_id); restaurant_id is kept here so rating lookups need no join through orders.
CREATE TABLE reviews (
    id            BIGINT        NOT NULL AUTO_INCREMENT,
    order_id      BIGINT        NOT NULL,
    customer_id   BIGINT        NOT NULL,
    restaurant_id BIGINT        NOT NULL,
    rating        INT           NOT NULL,
    comment       VARCHAR(1000) NULL,
    created_at    DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at    DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_reviews_order UNIQUE (order_id),
    CONSTRAINT fk_reviews_order FOREIGN KEY (order_id) REFERENCES orders (id),
    CONSTRAINT fk_reviews_customer FOREIGN KEY (customer_id) REFERENCES users (id),
    CONSTRAINT fk_reviews_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurants (id),
    CONSTRAINT ck_reviews_rating CHECK (rating BETWEEN 1 AND 5),
    KEY idx_reviews_restaurant_created (restaurant_id, created_at),
    KEY idx_reviews_customer (customer_id)
) ENGINE = InnoDB;

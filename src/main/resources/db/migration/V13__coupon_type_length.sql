-- FREE_DELIVERY is 13 characters long, but the column only had room for 12, so saving a free-delivery coupon always failed.
ALTER TABLE coupons
    MODIFY COLUMN discount_type VARCHAR(20) NOT NULL;

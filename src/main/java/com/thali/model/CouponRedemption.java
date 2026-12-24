package com.thali.model;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

/** One use of a coupon on one order. Counting these (ignoring cancelled orders) enforces the usage limits. */
@Entity
@Table(name = "coupon_redemptions")
public class CouponRedemption extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "coupon_id", nullable = false)
    private Coupon coupon;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false, unique = true)
    private Order order;

    protected CouponRedemption() {
    }

    public CouponRedemption(Coupon coupon, User user, Order order) {
        this.coupon = coupon;
        this.user = user;
        this.order = order;
    }

    public Coupon getCoupon() { return coupon; }
    public User getUser() { return user; }
    public Order getOrder() { return order; }
}

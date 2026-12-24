package com.thali.pattern.strategy.discount;

import com.thali.model.Coupon;
import com.thali.model.DiscountType;
import java.math.BigDecimal;

/**
 * Design pattern: Strategy. Each coupon type is one interchangeable way to turn a coupon into an amount off.
 * The price calculator does not know the types; it asks the factory for the strategy of the coupon's type.
 * A new coupon type is a new class (plus an enum value), with no change to the calculator or checkout.
 *
 * Implementations only calculate. Whether a coupon may be used at all (expiry, minimum order, usage limits)
 * is checked beforehand by {@code CouponService}.
 */
public interface DiscountStrategy {

    DiscountType type();

    /**
     * @param subtotal    food total before any discount
     * @param deliveryFee the restaurant's delivery fee
     * @return the discount; never more than the amount it applies to
     */
    Discount calculate(BigDecimal subtotal, BigDecimal deliveryFee, Coupon coupon);
}

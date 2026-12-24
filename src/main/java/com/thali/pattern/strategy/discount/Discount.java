package com.thali.pattern.strategy.discount;

import java.math.BigDecimal;

/**
 * What a coupon takes off: some of the food price, some of the delivery fee, or neither.
 *
 * @param itemDiscount     off the food subtotal
 * @param deliveryDiscount off the delivery fee
 */
public record Discount(BigDecimal itemDiscount, BigDecimal deliveryDiscount) {

    public static final Discount NONE = new Discount(new BigDecimal("0.00"), new BigDecimal("0.00"));
}

package com.thali.dto;

import java.math.BigDecimal;

/**
 * The itemized bill, line by line. All amounts have exactly two decimals.
 *
 * <pre>
 *   subtotal              food at menu prices
 * - discount              PERCENTAGE / FLAT coupon (0 if none)
 * = discountedSubtotal
 *   deliveryFee           the restaurant's fee
 * - deliveryDiscount      FREE_DELIVERY coupon (0 if none)
 * = deliveryCharged
 *   taxableAmount         discountedSubtotal + deliveryCharged
 * + gstAmount             taxableAmount x gstRate
 * = total                 what the customer pays
 * </pre>
 *
 * @param couponCode null when no coupon was applied
 */
public record PriceBreakdown(
    BigDecimal subtotal,
    String couponCode,
    BigDecimal discount,
    BigDecimal discountedSubtotal,
    BigDecimal deliveryFee,
    BigDecimal deliveryDiscount,
    BigDecimal deliveryCharged,
    BigDecimal taxableAmount,
    BigDecimal gstRate,
    BigDecimal gstAmount,
    BigDecimal total) {
}

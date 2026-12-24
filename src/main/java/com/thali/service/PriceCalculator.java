package com.thali.service;

import com.thali.dto.PriceBreakdown;
import com.thali.model.Coupon;
import com.thali.pattern.strategy.discount.Discount;
import com.thali.pattern.strategy.discount.DiscountStrategyFactory;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Builds the itemized bill. The one place where prices are combined, so a quote and the final order always agree.
 *
 * GST is charged on everything the customer pays before tax: the food after discount plus the delivery fee
 * after any waiver. It is rounded half-up to 2 decimals.
 */
@Component
public class PriceCalculator {

    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private final DiscountStrategyFactory discountStrategyFactory;
    private final BigDecimal gstRate;

    public PriceCalculator(DiscountStrategyFactory discountStrategyFactory,
                           @Value("${thali.pricing.gst-rate:0.05}") BigDecimal gstRate) {
        this.discountStrategyFactory = discountStrategyFactory;
        this.gstRate = gstRate;
    }

    /** @param coupon already validated by {@code CouponService}; may be null for "no coupon" */
    public PriceBreakdown calculate(BigDecimal subtotal, BigDecimal deliveryFee, Coupon coupon) {
        BigDecimal food = money(subtotal);
        BigDecimal fee = money(deliveryFee);

        Discount discount = coupon == null
            ? Discount.NONE
            : discountStrategyFactory.strategyFor(coupon.getDiscountType()).calculate(food, fee, coupon);

        BigDecimal discountedSubtotal = food.subtract(discount.itemDiscount());
        BigDecimal deliveryCharged = fee.subtract(discount.deliveryDiscount());
        BigDecimal taxable = discountedSubtotal.add(deliveryCharged);
        BigDecimal gst = taxable.multiply(gstRate).setScale(2, RoundingMode.HALF_UP);

        return new PriceBreakdown(food, coupon == null ? null : coupon.getCode(),
            discount.itemDiscount(), discountedSubtotal,
            fee, discount.deliveryDiscount(), deliveryCharged,
            taxable, gstRate, gst, taxable.add(gst));
    }

    private static BigDecimal money(BigDecimal amount) {
        return amount == null ? ZERO : amount.setScale(2, RoundingMode.HALF_UP);
    }
}

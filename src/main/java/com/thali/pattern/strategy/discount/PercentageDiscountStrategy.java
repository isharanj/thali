package com.thali.pattern.strategy.discount;

import com.thali.model.Coupon;
import com.thali.model.DiscountType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Component;

/**
 * Design pattern: Strategy (PERCENTAGE). Takes a percent off the food, rounded half-up to 2 decimals,
 * then limited by the coupon's optional maximum discount and never more than the food total.
 */
@Component
public class PercentageDiscountStrategy implements DiscountStrategy {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    @Override
    public DiscountType type() {
        return DiscountType.PERCENTAGE;
    }

    @Override
    public Discount calculate(BigDecimal subtotal, BigDecimal deliveryFee, Coupon coupon) {
        BigDecimal amount = subtotal.multiply(coupon.getDiscountValue()).divide(HUNDRED, 2, RoundingMode.HALF_UP);
        if (coupon.getMaxDiscount() != null) {
            amount = amount.min(coupon.getMaxDiscount());
        }
        amount = amount.min(subtotal).setScale(2, RoundingMode.HALF_UP);
        return new Discount(amount, Discount.NONE.deliveryDiscount());
    }
}

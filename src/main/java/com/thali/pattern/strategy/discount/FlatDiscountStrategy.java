package com.thali.pattern.strategy.discount;

import com.thali.model.Coupon;
import com.thali.model.DiscountType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Component;

/** Design pattern: Strategy (FLAT). Takes a fixed amount off the food, but never more than the food costs. */
@Component
public class FlatDiscountStrategy implements DiscountStrategy {

    @Override
    public DiscountType type() {
        return DiscountType.FLAT;
    }

    @Override
    public Discount calculate(BigDecimal subtotal, BigDecimal deliveryFee, Coupon coupon) {
        BigDecimal amount = coupon.getDiscountValue().min(subtotal).setScale(2, RoundingMode.HALF_UP);
        return new Discount(amount, Discount.NONE.deliveryDiscount());
    }
}

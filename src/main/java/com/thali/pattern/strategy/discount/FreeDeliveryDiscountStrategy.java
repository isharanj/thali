package com.thali.pattern.strategy.discount;

import com.thali.model.Coupon;
import com.thali.model.DiscountType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Component;

/** Design pattern: Strategy (FREE_DELIVERY). Waives the whole delivery fee and leaves the food price alone. */
@Component
public class FreeDeliveryDiscountStrategy implements DiscountStrategy {

    @Override
    public DiscountType type() {
        return DiscountType.FREE_DELIVERY;
    }

    @Override
    public Discount calculate(BigDecimal subtotal, BigDecimal deliveryFee, Coupon coupon) {
        return new Discount(Discount.NONE.itemDiscount(), deliveryFee.setScale(2, RoundingMode.HALF_UP));
    }
}

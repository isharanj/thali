package com.thali.pattern.strategy.discount;

import com.thali.model.DiscountType;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Design pattern: Factory. Picks the discount strategy for a coupon type. Spring passes in every strategy bean,
 * so a new strategy class is found automatically; startup fails if some coupon type has no strategy.
 */
@Component
public class DiscountStrategyFactory {

    private final Map<DiscountType, DiscountStrategy> strategies = new EnumMap<>(DiscountType.class);

    public DiscountStrategyFactory(List<DiscountStrategy> all) {
        for (DiscountStrategy strategy : all) {
            if (strategies.put(strategy.type(), strategy) != null) {
                throw new IllegalStateException("Two discount strategies handle " + strategy.type());
            }
        }
        for (DiscountType type : DiscountType.values()) {
            if (!strategies.containsKey(type)) {
                throw new IllegalStateException("No discount strategy for coupon type " + type);
            }
        }
    }

    public DiscountStrategy strategyFor(DiscountType type) {
        return strategies.get(type);
    }
}

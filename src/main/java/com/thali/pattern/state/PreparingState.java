package com.thali.pattern.state;

import com.thali.model.OrderStatus;
import com.thali.model.Role;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Design pattern: State (concrete state PREPARING). Food is being cooked, so nobody can cancel any more.
 * The only way forward is the delivery partner collecting it from the restaurant.
 */
@Component
public class PreparingState extends AbstractOrderState {

    public PreparingState() {
        super(Map.of(
            OrderAction.PICK_UP, Transition.to(OrderStatus.OUT_FOR_DELIVERY, Role.DELIVERY_PARTNER)));
    }

    @Override
    public OrderStatus status() {
        return OrderStatus.PREPARING;
    }
}

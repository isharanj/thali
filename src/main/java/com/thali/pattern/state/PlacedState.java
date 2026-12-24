package com.thali.pattern.state;

import com.thali.model.OrderStatus;
import com.thali.model.Role;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Design pattern: State (concrete state PLACED). The customer has just ordered.
 * The restaurant may accept or reject it; the customer may still cancel.
 */
@Component
public class PlacedState extends AbstractOrderState {

    public PlacedState() {
        super(Map.of(
            OrderAction.ACCEPT, Transition.to(OrderStatus.ACCEPTED, Role.RESTAURANT_OWNER),
            OrderAction.REJECT, Transition.to(OrderStatus.CANCELLED, Role.RESTAURANT_OWNER),
            OrderAction.CANCEL, Transition.to(OrderStatus.CANCELLED, Role.CUSTOMER)));
    }

    @Override
    public OrderStatus status() {
        return OrderStatus.PLACED;
    }
}

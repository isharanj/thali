package com.thali.pattern.state;

import com.thali.model.OrderStatus;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Design pattern: Factory. Turns the status stored in the database into the matching state object.
 * Spring hands in every OrderState bean, so a new state class is picked up without editing this factory;
 * startup fails loudly if some status has no state class.
 */
@Component
public class OrderStateFactory {

    private final Map<OrderStatus, OrderState> states = new EnumMap<>(OrderStatus.class);

    public OrderStateFactory(List<OrderState> allStates) {
        for (OrderState state : allStates) {
            if (states.put(state.status(), state) != null) {
                throw new IllegalStateException("Two state classes handle " + state.status());
            }
        }
        for (OrderStatus status : OrderStatus.values()) {
            if (!states.containsKey(status)) {
                throw new IllegalStateException("No state class for order status " + status);
            }
        }
    }

    public OrderState stateFor(OrderStatus status) {
        return states.get(status);
    }
}

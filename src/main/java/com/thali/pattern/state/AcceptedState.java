package com.thali.pattern.state;

import com.thali.model.OrderStatus;
import com.thali.model.Role;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Design pattern: State (concrete state ACCEPTED). The restaurant took the order but has not started cooking.
 * The kitchen can start preparing; the customer can still cancel (the last moment to do so).
 * The restaurant can no longer reject: it already accepted.
 */
@Component
public class AcceptedState extends AbstractOrderState {

    public AcceptedState() {
        super(Map.of(
            OrderAction.START_PREPARING, Transition.to(OrderStatus.PREPARING, Role.RESTAURANT_OWNER),
            OrderAction.CANCEL, Transition.to(OrderStatus.CANCELLED, Role.CUSTOMER)));
    }

    @Override
    public OrderStatus status() {
        return OrderStatus.ACCEPTED;
    }
}

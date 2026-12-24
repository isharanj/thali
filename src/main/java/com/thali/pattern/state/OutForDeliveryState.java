package com.thali.pattern.state;

import com.thali.model.OrderStatus;
import com.thali.model.Role;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Design pattern: State (concrete state OUT_FOR_DELIVERY). With the delivery partner; only they can mark it delivered. */
@Component
public class OutForDeliveryState extends AbstractOrderState {

    public OutForDeliveryState() {
        super(Map.of(
            OrderAction.DELIVER, Transition.to(OrderStatus.DELIVERED, Role.DELIVERY_PARTNER)));
    }

    @Override
    public OrderStatus status() {
        return OrderStatus.OUT_FOR_DELIVERY;
    }
}

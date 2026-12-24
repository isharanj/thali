package com.thali.pattern.state;

import com.thali.model.OrderStatus;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Design pattern: State (concrete state DELIVERED). Terminal: no action is possible. */
@Component
public class DeliveredState extends AbstractOrderState {

    public DeliveredState() {
        super(Map.of());
    }

    @Override
    public OrderStatus status() {
        return OrderStatus.DELIVERED;
    }
}

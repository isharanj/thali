package com.thali.pattern.state;

import com.thali.model.OrderStatus;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Design pattern: State (concrete state CANCELLED). Terminal: cancelled or rejected orders cannot be revived. */
@Component
public class CancelledState extends AbstractOrderState {

    public CancelledState() {
        super(Map.of());
    }

    @Override
    public OrderStatus status() {
        return OrderStatus.CANCELLED;
    }
}

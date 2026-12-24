package com.thali.pattern.state;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.thali.model.OrderStatus;
import java.util.List;
import org.junit.jupiter.api.Test;

class OrderStateFactoryTest {

    private static List<OrderState> allStates() {
        return List.of(new PlacedState(), new AcceptedState(), new PreparingState(),
            new OutForDeliveryState(), new DeliveredState(), new CancelledState());
    }

    @Test
    void returnsTheMatchingStateForEveryStatus() {
        OrderStateFactory factory = new OrderStateFactory(allStates());

        assertThat(factory.stateFor(OrderStatus.PLACED)).isInstanceOf(PlacedState.class);
        assertThat(factory.stateFor(OrderStatus.ACCEPTED)).isInstanceOf(AcceptedState.class);
        assertThat(factory.stateFor(OrderStatus.PREPARING)).isInstanceOf(PreparingState.class);
        assertThat(factory.stateFor(OrderStatus.OUT_FOR_DELIVERY)).isInstanceOf(OutForDeliveryState.class);
        assertThat(factory.stateFor(OrderStatus.DELIVERED)).isInstanceOf(DeliveredState.class);
        assertThat(factory.stateFor(OrderStatus.CANCELLED)).isInstanceOf(CancelledState.class);
    }

    @Test
    void startupFailsIfAStatusHasNoStateClass() {
        List<OrderState> withoutCancelled = List.of(new PlacedState(), new AcceptedState(), new PreparingState(),
            new OutForDeliveryState(), new DeliveredState());

        assertThatThrownBy(() -> new OrderStateFactory(withoutCancelled))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("CANCELLED");
    }

    @Test
    void startupFailsIfTwoClassesClaimTheSameStatus() {
        List<OrderState> duplicated = List.of(new PlacedState(), new PlacedState(), new AcceptedState(), new PreparingState(),
            new OutForDeliveryState(), new DeliveredState(), new CancelledState());

        assertThatThrownBy(() -> new OrderStateFactory(duplicated))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("PLACED");
    }
}

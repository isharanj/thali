package com.thali.service;

import static com.thali.support.TestEntities.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.thali.exception.ActionNotPermittedException;
import com.thali.exception.InvalidOrderTransitionException;
import com.thali.exception.PaymentGatewayException;
import com.thali.model.Order;
import com.thali.model.OrderStatus;
import com.thali.model.OrderStatusHistory;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.pattern.observer.OrderStatusChangedEvent;
import com.thali.pattern.state.AcceptedState;
import com.thali.pattern.state.CancelledState;
import com.thali.pattern.state.DeliveredState;
import com.thali.pattern.state.OrderAction;
import com.thali.pattern.state.OrderStateFactory;
import com.thali.pattern.state.OutForDeliveryState;
import com.thali.pattern.state.PlacedState;
import com.thali.pattern.state.PreparingState;
import com.thali.repository.OrderStatusHistoryRepository;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

@ExtendWith(MockitoExtension.class)
class OrderStatusServiceTest {

    @Mock OrderStatusHistoryRepository historyRepository;
    @Mock ApplicationEventPublisher eventPublisher;
    @Mock PaymentService paymentService;

    private OrderStatusService service;

    private final User customer = withId(new User("asha@example.com", "h", "Asha", Role.CUSTOMER), 1L);
    private final User owner = withId(new User("owner@example.com", "h", "Ravi", Role.RESTAURANT_OWNER), 2L);
    private Order order;

    @BeforeEach
    void setUp() {
        OrderStateFactory realFactory = new OrderStateFactory(List.of(new PlacedState(), new AcceptedState(), new PreparingState(),
            new OutForDeliveryState(), new DeliveredState(), new CancelledState()));
        service = new OrderStatusService(realFactory, historyRepository, eventPublisher, paymentService);
        Restaurant restaurant = withId(new Restaurant(owner, "Spice Hub", "12 MG Road", "Pune"), 10L);
        order = withId(new Order(customer, restaurant, "4 FC Road, Pune"), 42L);
    }

    @Test
    void recordPlacedWritesFirstHistoryRowAndPublishesEvent() {
        service.recordPlaced(order, customer);

        ArgumentCaptor<OrderStatusHistory> saved = ArgumentCaptor.forClass(OrderStatusHistory.class);
        verify(historyRepository).save(saved.capture());
        assertThat(saved.getValue().getFromStatus()).isNull();
        assertThat(saved.getValue().getToStatus()).isEqualTo(OrderStatus.PLACED);
        assertThat(saved.getValue().getChangedBy()).isSameAs(customer);

        OrderStatusChangedEvent event = capturedEvent();
        assertThat(event.orderId()).isEqualTo(42L);
        assertThat(event.from()).isNull();
        assertThat(event.to()).isEqualTo(OrderStatus.PLACED);
        assertThat(event.actorRole()).isEqualTo(Role.CUSTOMER);
        assertThat(event.customerEmail()).isEqualTo("asha@example.com");
        assertThat(event.restaurantOwnerEmail()).isEqualTo("owner@example.com");
        assertThat(event.restaurantName()).isEqualTo("Spice Hub");
    }

    @Test
    void allowedActionChangesStatusRecordsHistoryAndPublishesEvent() {
        service.apply(order, OrderAction.ACCEPT, owner, "Accepted by restaurant");

        assertThat(order.getStatus()).isEqualTo(OrderStatus.ACCEPTED);
        ArgumentCaptor<OrderStatusHistory> saved = ArgumentCaptor.forClass(OrderStatusHistory.class);
        verify(historyRepository).save(saved.capture());
        assertThat(saved.getValue().getFromStatus()).isEqualTo(OrderStatus.PLACED);
        assertThat(saved.getValue().getToStatus()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(saved.getValue().getChangedBy()).isSameAs(owner);
        assertThat(saved.getValue().getNote()).isEqualTo("Accepted by restaurant");

        OrderStatusChangedEvent event = capturedEvent();
        assertThat(event.from()).isEqualTo(OrderStatus.PLACED);
        assertThat(event.to()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(event.actorRole()).isEqualTo(Role.RESTAURANT_OWNER);
    }

    @Test
    void deliveryPartnerPickUpMovesTheOrderOutForDelivery() {
        User rider = withId(new User("rider@example.com", "h", "Rohan", Role.DELIVERY_PARTNER), 3L);
        order.setStatus(OrderStatus.PREPARING);

        service.apply(order, OrderAction.PICK_UP, rider, "Picked up by Rohan");

        assertThat(order.getStatus()).isEqualTo(OrderStatus.OUT_FOR_DELIVERY);
        OrderStatusChangedEvent event = capturedEvent();
        assertThat(event.from()).isEqualTo(OrderStatus.PREPARING);
        assertThat(event.to()).isEqualTo(OrderStatus.OUT_FOR_DELIVERY);
        assertThat(event.actorRole()).isEqualTo(Role.DELIVERY_PARTNER);
    }

    @Test
    void restaurantCannotPickUpItsOwnOrder() {
        order.setStatus(OrderStatus.PREPARING);

        assertThatThrownBy(() -> service.apply(order, OrderAction.PICK_UP, owner, "no"))
            .isInstanceOf(ActionNotPermittedException.class);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PREPARING);
        verify(historyRepository, never()).save(any());
    }

    @Test
    void cancellingSettlesThePaymentBeforeAnythingElseChanges() {
        service.apply(order, OrderAction.CANCEL, customer, "changed my mind");

        verify(paymentService).settleCancelledOrder(order);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
    }

    @Test
    void rejectingByTheRestaurantAlsoSettlesThePayment() {
        service.apply(order, OrderAction.REJECT, owner, "out of stock");

        verify(paymentService).settleCancelledOrder(order);
    }

    @Test
    void ifTheRefundFailsTheOrderIsLeftExactlyAsItWasAndNothingIsRecorded() {
        doThrow(new PaymentGatewayException("refund refused", null)).when(paymentService).settleCancelledOrder(order);

        assertThatThrownBy(() -> service.apply(order, OrderAction.CANCEL, customer, "cancel"))
            .isInstanceOf(PaymentGatewayException.class);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PLACED); // still cancellable, nothing half-done
        verify(historyRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any(Object.class));
    }

    @Test
    void statusChangesThatAreNotCancellationsLeaveThePaymentAlone() {
        service.apply(order, OrderAction.ACCEPT, owner, "ok");

        verify(paymentService, never()).settleCancelledOrder(any());
    }

    @Test
    void forbiddenTransitionChangesNothingAndPublishesNothing() {
        order.setStatus(OrderStatus.PREPARING);

        assertThatThrownBy(() -> service.apply(order, OrderAction.CANCEL, customer, "too late"))
            .isInstanceOf(InvalidOrderTransitionException.class)
            .hasMessageContaining("PREPARING");

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PREPARING);
        verify(historyRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any(Object.class));
    }

    @Test
    void wrongRoleChangesNothingAndPublishesNothing() {
        assertThatThrownBy(() -> service.apply(order, OrderAction.ACCEPT, customer, "sneaky"))
            .isInstanceOf(ActionNotPermittedException.class);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PLACED);
        verify(historyRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any(Object.class));
    }

    private OrderStatusChangedEvent capturedEvent() {
        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher).publishEvent(event.capture());
        return (OrderStatusChangedEvent) event.getValue();
    }
}

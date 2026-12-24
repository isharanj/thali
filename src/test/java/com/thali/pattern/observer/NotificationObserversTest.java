package com.thali.pattern.observer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.thali.model.OrderStatus;
import com.thali.model.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@ExtendWith(MockitoExtension.class)
class NotificationObserversTest {

    @Mock NotificationSender sender;

    private CustomerNotificationObserver customerObserver;
    private RestaurantNotificationObserver restaurantObserver;
    private DeliveryPartnerNotificationObserver partnerObserver;

    @BeforeEach
    void setUp() {
        customerObserver = new CustomerNotificationObserver(sender);
        restaurantObserver = new RestaurantNotificationObserver(sender);
        partnerObserver = new DeliveryPartnerNotificationObserver(sender);
    }

    private static OrderStatusChangedEvent event(OrderStatus from, OrderStatus to, Role actor) {
        return new OrderStatusChangedEvent(42L, from, to, actor, "Spice Hub", "asha@example.com", "owner@example.com");
    }

    // ---- customer: told about every step ----

    @Test
    void customerHearsAboutEveryStatus() {
        customerObserver.onOrderStatusChanged(event(null, OrderStatus.PLACED, Role.CUSTOMER));
        customerObserver.onOrderStatusChanged(event(OrderStatus.PLACED, OrderStatus.ACCEPTED, Role.RESTAURANT_OWNER));
        customerObserver.onOrderStatusChanged(event(OrderStatus.ACCEPTED, OrderStatus.PREPARING, Role.RESTAURANT_OWNER));
        customerObserver.onOrderStatusChanged(event(OrderStatus.PREPARING, OrderStatus.OUT_FOR_DELIVERY, Role.DELIVERY_PARTNER));
        customerObserver.onOrderStatusChanged(event(OrderStatus.OUT_FOR_DELIVERY, OrderStatus.DELIVERED, Role.DELIVERY_PARTNER));

        verify(sender).send(eq("asha@example.com"), eq("Order #42"), contains("received your order #42"));
        verify(sender).send(eq("asha@example.com"), eq("Order #42"), contains("accepted your order #42"));
        verify(sender).send(eq("asha@example.com"), eq("Order #42"), contains("is preparing your order #42"));
        verify(sender).send(eq("asha@example.com"), eq("Order #42"), contains("on its way"));
        verify(sender).send(eq("asha@example.com"), eq("Order #42"), contains("was delivered"));
    }

    @Test
    void customerMessageDiffersForSelfCancelAndRestaurantRejection() {
        customerObserver.onOrderStatusChanged(event(OrderStatus.PLACED, OrderStatus.CANCELLED, Role.CUSTOMER));
        customerObserver.onOrderStatusChanged(event(OrderStatus.PLACED, OrderStatus.CANCELLED, Role.RESTAURANT_OWNER));

        verify(sender).send(eq("asha@example.com"), org.mockito.ArgumentMatchers.any(), contains("You cancelled order #42"));
        verify(sender).send(eq("asha@example.com"), org.mockito.ArgumentMatchers.any(), contains("could not take your order #42"));
    }

    // ---- restaurant: only what it did not do itself ----

    @Test
    void restaurantIsToldAboutNewOrdersAndCustomerCancellations() {
        restaurantObserver.onOrderStatusChanged(event(null, OrderStatus.PLACED, Role.CUSTOMER));
        restaurantObserver.onOrderStatusChanged(event(OrderStatus.ACCEPTED, OrderStatus.CANCELLED, Role.CUSTOMER));

        verify(sender).send(eq("owner@example.com"), eq("New order #42"), contains("waiting for you"));
        verify(sender).send(eq("owner@example.com"), eq("Order #42 cancelled"), contains("customer cancelled"));
    }

    @Test
    void restaurantIsNotToldAboutItsOwnOrThePartnersActions() {
        restaurantObserver.onOrderStatusChanged(event(OrderStatus.PLACED, OrderStatus.ACCEPTED, Role.RESTAURANT_OWNER));
        restaurantObserver.onOrderStatusChanged(event(OrderStatus.PLACED, OrderStatus.CANCELLED, Role.RESTAURANT_OWNER)); // its own rejection
        restaurantObserver.onOrderStatusChanged(event(OrderStatus.ACCEPTED, OrderStatus.PREPARING, Role.RESTAURANT_OWNER));
        restaurantObserver.onOrderStatusChanged(event(OrderStatus.PREPARING, OrderStatus.OUT_FOR_DELIVERY, Role.DELIVERY_PARTNER));
        restaurantObserver.onOrderStatusChanged(event(OrderStatus.OUT_FOR_DELIVERY, OrderStatus.DELIVERED, Role.DELIVERY_PARTNER));

        verifyNoInteractions(sender);
    }

    // ---- delivery partner: told when a delivery is offered ----

    @Test
    void partnerIsToldWhenADeliveryIsOfferedToThem() {
        partnerObserver.onDeliveryAssigned(new DeliveryAssignedEvent(42L, "rider@example.com", "Spice Hub"));

        verify(sender).send(eq("rider@example.com"), eq("Delivery for order #42"), contains("offered to you"));
    }

    // ---- when they run ----

    @Test
    void observersListenOnlyAfterTheTransactionCommits() throws NoSuchMethodException {
        TransactionalEventListener customer = CustomerNotificationObserver.class
            .getMethod("onOrderStatusChanged", OrderStatusChangedEvent.class).getAnnotation(TransactionalEventListener.class);
        TransactionalEventListener restaurant = RestaurantNotificationObserver.class
            .getMethod("onOrderStatusChanged", OrderStatusChangedEvent.class).getAnnotation(TransactionalEventListener.class);
        TransactionalEventListener partner = DeliveryPartnerNotificationObserver.class
            .getMethod("onDeliveryAssigned", DeliveryAssignedEvent.class).getAnnotation(TransactionalEventListener.class);

        assertThat(customer).isNotNull();
        assertThat(restaurant).isNotNull();
        assertThat(partner).isNotNull();
        assertThat(customer.phase()).isEqualTo(TransactionPhase.AFTER_COMMIT);
        assertThat(restaurant.phase()).isEqualTo(TransactionPhase.AFTER_COMMIT);
        assertThat(partner.phase()).isEqualTo(TransactionPhase.AFTER_COMMIT);
    }
}

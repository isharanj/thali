package com.thali.pattern.observer;

import com.thali.model.OrderStatus;
import com.thali.model.Role;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Design pattern: Observer (second observer). Tells the restaurant owner about things they did not do themselves:
 * a new order arriving, and the customer cancelling.
 */
@Component
public class RestaurantNotificationObserver {

    private final NotificationSender sender;

    public RestaurantNotificationObserver(NotificationSender sender) {
        this.sender = sender;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderStatusChanged(OrderStatusChangedEvent event) {
        if (event.to() == OrderStatus.PLACED) {
            sender.send(event.restaurantOwnerEmail(), "New order #" + event.orderId(),
                "A new order #" + event.orderId() + " is waiting for you to accept.");
        } else if (event.to() == OrderStatus.CANCELLED && event.actorRole() == Role.CUSTOMER) {
            sender.send(event.restaurantOwnerEmail(), "Order #" + event.orderId() + " cancelled",
                "The customer cancelled order #" + event.orderId() + ".");
        }
    }
}

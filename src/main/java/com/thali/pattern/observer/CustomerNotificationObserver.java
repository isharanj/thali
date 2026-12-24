package com.thali.pattern.observer;

import com.thali.model.Role;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Design pattern: Observer (one of three observers). Tells the customer about every step of their order.
 * It runs only AFTER the transaction commits: if the status change is rolled back (e.g. two people changed the
 * order at once), nobody gets a notification about something that did not happen.
 */
@Component
public class CustomerNotificationObserver {

    private final NotificationSender sender;

    public CustomerNotificationObserver(NotificationSender sender) {
        this.sender = sender;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderStatusChanged(OrderStatusChangedEvent event) {
        sender.send(event.customerEmail(), "Order #" + event.orderId(), messageFor(event));
    }

    private String messageFor(OrderStatusChangedEvent event) {
        long id = event.orderId();
        String restaurant = event.restaurantName();
        return switch (event.to()) {
            case PLACED -> "We received your order #" + id + " from " + restaurant + ".";
            case ACCEPTED -> restaurant + " accepted your order #" + id + ".";
            case PREPARING -> restaurant + " is preparing your order #" + id + ".";
            case OUT_FOR_DELIVERY -> "Your order #" + id + " is on its way.";
            case DELIVERED -> "Your order #" + id + " was delivered. Enjoy your meal!";
            case CANCELLED -> event.actorRole() == Role.CUSTOMER
                ? "You cancelled order #" + id + "."
                : restaurant + " could not take your order #" + id + ". It was cancelled.";
        };
    }
}

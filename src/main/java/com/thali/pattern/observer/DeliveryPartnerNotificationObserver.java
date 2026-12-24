package com.thali.pattern.observer;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Design pattern: Observer (third observer). Tells a delivery partner when a delivery is offered to them. */
@Component
public class DeliveryPartnerNotificationObserver {

    private final NotificationSender sender;

    public DeliveryPartnerNotificationObserver(NotificationSender sender) {
        this.sender = sender;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onDeliveryAssigned(DeliveryAssignedEvent event) {
        sender.send(event.partnerEmail(), "Delivery for order #" + event.orderId(),
            "Order #" + event.orderId() + " from " + event.restaurantName() + " is offered to you. Please accept it.");
    }
}
